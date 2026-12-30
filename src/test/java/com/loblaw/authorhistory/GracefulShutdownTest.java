package com.loblaw.authorhistory;

import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

class GracefulShutdownTest {

    @RegisterExtension
    static final WireMockExtension hackerRank =
            WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    @Test
    @Timeout(30)
    void finishesRunningRequestAndRefusesNewOnes() throws Exception {
        hackerRank.stubFor(get(anyUrl()).willReturn(okJson("""
                {"page": 1, "per_page": 10, "total": 1, "total_pages": 1, "data": [{"title": "done"}]}
                """).withFixedDelay(1500)));
        ConfigurableApplicationContext app = new SpringApplicationBuilder(AuthorHistoryApplication.class)
                .run("--server.port=0", "--hackerrank.base-url=" + hackerRank.baseUrl());

        try (HttpClient caller = HttpClient.newHttpClient()) {
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:%s/authors/epaga/history"
                    .formatted(app.getEnvironment().getProperty("local.server.port")))).build();
            CompletableFuture<HttpResponse<String>> running =
                    caller.sendAsync(request, HttpResponse.BodyHandlers.ofString());
            waitUntilFetching(app);

            app.close();

            assertThat(running.get().statusCode()).isEqualTo(200);
            assertThat(running.get().body()).isEqualTo("[\"done\"]");
            assertThatThrownBy(() -> caller.send(request, HttpResponse.BodyHandlers.ofString()))
                    .isInstanceOf(ConnectException.class);
        } finally {
            app.close();
        }
    }

    private static void waitUntilFetching(ConfigurableApplicationContext app) throws InterruptedException {
        ThreadPoolExecutor pool = (ThreadPoolExecutor) app.getBean(ExecutorService.class);
        while (pool.getActiveCount() == 0) {
            Thread.sleep(10);
        }
    }
}
