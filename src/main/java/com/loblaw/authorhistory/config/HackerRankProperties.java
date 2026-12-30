package com.loblaw.authorhistory.config;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param maxConcurrentCalls limit for the whole application, not per request
 * @param overallDeadline how long one request may take, including all pages, retries and queueing
 */
@Validated
@ConfigurationProperties("hackerrank")
public record HackerRankProperties(
        @NotNull URI baseUrl,
        @Min(1) int maxConcurrentCalls,
        @NotNull @DurationMin(millis = 1) Duration overallDeadline) {
}
