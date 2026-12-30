package com.loblaw.authorhistory.config;

import com.loblaw.authorhistory.concurrent.ParallelRunner;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class HackerRankExecutorConfig {

    /**
     * Shared by all requests, so that our load on HackerRank has one fixed ceiling. By the time Spring stops
     * it, in-flight requests have already had their graceful shutdown period.
     */
    @Bean(destroyMethod = "shutdownNow")
    ExecutorService hackerRankExecutor(HackerRankProperties properties) {
        return Executors.newFixedThreadPool(
                properties.maxConcurrentCalls(), Thread.ofPlatform().name("hackerrank-", 1).factory());
    }

    @Bean
    ParallelRunner parallelRunner(ExecutorService hackerRankExecutor) {
        return new ParallelRunner(hackerRankExecutor);
    }
}
