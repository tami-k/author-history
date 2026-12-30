package com.loblaw.authorhistory.client;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.loblaw.authorhistory.exception.HackerRankUnavailableException;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** The stub needs 10 s to answer, so a call that ends within 3 s can only have been timed out. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "spring.http.clients.read-timeout=300ms",
        "hackerrank.retry.max-retries=0"
})
class RestHackerRankClientTimeoutTest {

    private static final String BODY = """
            {"page": 1, "per_page": 10, "total": 0, "total_pages": 0, "data": []}
            """;

    @RegisterExtension
    static final WireMockExtension hackerRank =
            WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    @DynamicPropertySource
    static void pointClientAtStub(DynamicPropertyRegistry registry) {
        registry.add("hackerrank.base-url", hackerRank::baseUrl);
    }

    @Autowired
    HackerRankClient client;

    @Test
    void givesUpWhenNoResponseArrives() {
        assertTimesOut(okJson(BODY).withFixedDelay(10_000));
    }

    @Test
    void givesUpWhenBodyArrivesTooSlowly() {
        assertTimesOut(okJson(BODY).withChunkedDribbleDelay(20, 10_000));
    }

    private void assertTimesOut(ResponseDefinitionBuilder slowResponse) {
        hackerRank.stubFor(get(urlPathEqualTo("/articles")).willReturn(slowResponse));

        assertTimeoutPreemptively(Duration.ofSeconds(3), () ->
                assertThatThrownBy(() -> client.fetchArticles("epaga", 1))
                        .isInstanceOf(HackerRankUnavailableException.class));
    }
}
