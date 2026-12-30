package com.loblaw.authorhistory.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class HackerRankPropertiesTest {

    private final ApplicationContextRunner contextRunner =
            new ApplicationContextRunner().withUserConfiguration(TestConfig.class).withPropertyValues(
                    "hackerrank.base-url=http://localhost:1234/api",
                    "hackerrank.max-concurrent-calls=1",
                    "hackerrank.overall-deadline=8s");

    @Test
    void bindsProperties() {
        contextRunner.run(context -> assertThat(context.getBean(HackerRankProperties.class)).isEqualTo(
                new HackerRankProperties(URI.create("http://localhost:1234/api"), 1, Duration.ofSeconds(8))));
    }

    @ParameterizedTest
    @CsvSource({
            "hackerrank.base-url=, baseUrl",
            "hackerrank.max-concurrent-calls=0, maxConcurrentCalls",
            "hackerrank.overall-deadline=, overallDeadline",
            "hackerrank.overall-deadline=0s, overallDeadline"
    })
    void failsStartupWithInvalidProperty(String property, String field) {
        contextRunner.withPropertyValues(property)
                .run(context -> assertThat(context).getFailure().rootCause().hasMessageContaining(field));
    }

    @EnableConfigurationProperties(HackerRankProperties.class)
    static class TestConfig {
    }
}
