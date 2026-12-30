package com.loblaw.authorhistory.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.loblaw.authorhistory.concurrent.Deadline;
import com.loblaw.authorhistory.concurrent.ParallelRunner;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class HackerRankExecutorConfigTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(HackerRankExecutorConfig.class, TestConfig.class)
            .withPropertyValues("hackerrank.base-url=http://unused", "hackerrank.max-concurrent-calls=3",
                    "hackerrank.overall-deadline=1m");

    @Test
    void limitsThreadsToMaxConcurrentCalls() {
        contextRunner.run(context -> assertThat((ThreadPoolExecutor) context.getBean(ExecutorService.class))
                .extracting(ThreadPoolExecutor::getMaximumPoolSize).isEqualTo(3));
    }

    @Test
    void runsParallelCallsOnTheHackerRankPool() {
        contextRunner.run(context -> assertThat(context.getBean(ParallelRunner.class)
                .runAll(List.of(() -> Thread.currentThread().getName()), Deadline.after(Duration.ofSeconds(5))))
                .singleElement().asString().startsWith("hackerrank-"));
    }

    @EnableConfigurationProperties(HackerRankProperties.class)
    static class TestConfig {
    }
}
