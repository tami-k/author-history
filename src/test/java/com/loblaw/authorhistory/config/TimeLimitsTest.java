package com.loblaw.authorhistory.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.time.Duration;
import java.util.Properties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

/** The limits in application.properties only work together. Changing one can silently break another. */
class TimeLimitsTest {

    private Properties properties;
    private int maxRetries;
    private double multiplier;
    private Duration initialBackoff;
    private Duration jitter;

    @BeforeEach
    void readProperties() throws IOException {
        properties = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application.properties"));
        maxRetries = Integer.parseInt(properties.getProperty("hackerrank.retry.max-retries"));
        multiplier = Double.parseDouble(properties.getProperty("hackerrank.retry.backoff-multiplier"));
        initialBackoff = duration("hackerrank.retry.initial-backoff");
        jitter = duration("hackerrank.retry.backoff-jitter");
    }

    @Test
    void deadlineLeavesRoomForOneCallToUseAllItsRetries() {
        Duration attempts = duration("spring.http.clients.read-timeout").multipliedBy(maxRetries + 1);

        assertThat(duration("hackerrank.overall-deadline")).isGreaterThan(attempts.plus(longestTotalBackoff()));
    }

    @Test
    void backoffOutlastsRateLimitThatResetsEverySecond() {
        assertThat(shortestTotalBackoff()).isGreaterThanOrEqualTo(Duration.ofSeconds(1));
    }

    @Test
    void shutdownWaitsLongerThanAnyRequestCanTake() {
        assertThat(duration("spring.lifecycle.timeout-per-shutdown-phase"))
                .isGreaterThan(duration("hackerrank.overall-deadline"));
    }

    private Duration longestTotalBackoff() {
        double millis = 0;
        for (int retry = 0; retry < maxRetries; retry++) {
            millis += initialBackoff.plus(jitter).toMillis() * Math.pow(multiplier, retry);
        }
        return Duration.ofMillis((long) millis);
    }

    /** Spring never waits less than the initial backoff, so jitter can only shorten the later waits. */
    private Duration shortestTotalBackoff() {
        double millis = maxRetries > 0 ? initialBackoff.toMillis() : 0;
        for (int retry = 1; retry < maxRetries; retry++) {
            millis += initialBackoff.minus(jitter).toMillis() * Math.pow(multiplier, retry);
        }
        return Duration.ofMillis((long) millis);
    }

    private Duration duration(String property) {
        return DurationStyle.detectAndParse(properties.getProperty(property));
    }
}
