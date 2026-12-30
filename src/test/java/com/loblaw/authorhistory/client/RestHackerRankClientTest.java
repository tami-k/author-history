package com.loblaw.authorhistory.client;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import com.loblaw.authorhistory.client.dto.Article;
import com.loblaw.authorhistory.client.dto.ArticleUser;
import com.loblaw.authorhistory.client.dto.PageResponse;
import com.loblaw.authorhistory.exception.HackerRankException;
import com.loblaw.authorhistory.exception.HackerRankResponseException;
import com.loblaw.authorhistory.exception.HackerRankUnavailableException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Real HTTP against a local stub, through the client bean exactly as the application wires it. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "spring.http.clients.read-timeout=20s",
        "hackerrank.retry.initial-backoff=20ms",
        "hackerrank.retry.backoff-multiplier=10",
        "hackerrank.retry.backoff-jitter=0ms"
})
class RestHackerRankClientTest {

    @RegisterExtension
    static final WireMockExtension hackerRank =
            WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    @DynamicPropertySource
    static void pointClientAtStub(DynamicPropertyRegistry registry) {
        registry.add("hackerrank.base-url", () -> hackerRank.baseUrl() + "/api");
    }

    @Autowired
    HackerRankClient client;

    @Test
    void findsUserByUsername() throws IOException {
        hackerRank.stubFor(get(urlPathEqualTo("/api/article_users"))
                .withQueryParam("username", equalTo("guelo"))
                .willReturn(okJson(fixture("user-empty-about.json"))));

        assertThat(client.findUser("guelo")).contains(new ArticleUser("guelo", ""));
    }

    @Test
    void returnsEmptyForUnknownUser() throws IOException {
        hackerRank.stubFor(get(urlPathEqualTo("/api/article_users"))
                .willReturn(okJson(fixture("user-unknown.json"))));

        assertThat(client.findUser("nosuchuser")).isEmpty();
    }

    @Test
    void fetchesRequestedPageOfArticles() throws IOException {
        hackerRank.stubFor(get(urlPathEqualTo("/api/articles"))
                .withQueryParam("author", equalTo("coloneltcb"))
                .withQueryParam("page", equalTo("2"))
                .willReturn(okJson(fixture("articles-coloneltcb-page-2.json"))));

        PageResponse<Article> response = client.fetchArticles("coloneltcb", 2);

        assertThat(response.page()).isEqualTo(2);
        assertThat(response.totalPages()).isEqualTo(2);
        assertThat(response.data()).hasSize(4);
    }

    @Test
    void encodesReservedCharactersInAuthor() throws IOException {
        String author = "a&page=9 +é%";
        hackerRank.stubFor(get(urlPathEqualTo("/api/articles"))
                .withQueryParam("author", equalTo(author))
                .withQueryParam("page", equalTo("1"))
                .willReturn(okJson(fixture("articles-wisnorcan.json"))));

        assertThat(client.fetchArticles(author, 1).data()).hasSize(2);
    }

    @ParameterizedTest
    @ValueSource(ints = {429, 500, 503})
    void reportsTransientStatusAsUnavailable(int status) {
        hackerRank.stubFor(get(urlPathEqualTo("/api/articles")).willReturn(aResponse().withStatus(status)));

        assertArticlesFailWith(HackerRankUnavailableException.class);
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 404})
    void reportsRejectedCallAsBadResponse(int status) {
        hackerRank.stubFor(get(urlPathEqualTo("/api/articles")).willReturn(aResponse().withStatus(status)));

        assertArticlesFailWith(HackerRankResponseException.class);
    }

    @ParameterizedTest
    @EnumSource(value = Fault.class, names = {
            "CONNECTION_RESET_BY_PEER", "EMPTY_RESPONSE", "MALFORMED_RESPONSE_CHUNK"})
    void reportsBrokenConnectionAsUnavailable(Fault fault) {
        hackerRank.stubFor(get(urlPathEqualTo("/api/articles")).willReturn(aResponse().withFault(fault)));

        assertArticlesFailWith(HackerRankUnavailableException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "not json",
            "null",
            "{\"error\": \"Invalid page number\"}",
            // No total_pages: we would not know whether more pages exist.
            "{\"page\": 1, \"per_page\": 10, \"total\": 14, \"data\": []}",
            "{\"page\": 1, \"per_page\": 10, \"total\": 14, \"total_pages\": null, \"data\": []}",
            // No data.
            "{\"page\": 1, \"per_page\": 10, \"total\": 14, \"total_pages\": 2}"
    })
    void reportsUnusableSuccessBodyAsBadResponse(String body) {
        hackerRank.stubFor(get(urlPathEqualTo("/api/articles")).willReturn(okJson(body)));

        assertArticlesFailWith(HackerRankResponseException.class);
    }

    @Test
    void reportsFailedUserLookupInsteadOfTreatingItAsUnknown() {
        hackerRank.stubFor(get(urlPathEqualTo("/api/article_users")).willReturn(aResponse().withStatus(500)));

        assertThatExceptionOfType(HackerRankUnavailableException.class).isThrownBy(() -> client.findUser("epaga"));
    }

    @Test
    void succeedsOnThirdAttempt() throws IOException {
        hackerRank.stubFor(get(urlPathEqualTo("/api/articles")).inScenario("flaky")
                .whenScenarioStateIs(Scenario.STARTED)
                .willReturn(aResponse().withStatus(503)).willSetStateTo("failed once"));
        hackerRank.stubFor(get(urlPathEqualTo("/api/articles")).inScenario("flaky")
                .whenScenarioStateIs("failed once")
                .willReturn(aResponse().withFault(Fault.EMPTY_RESPONSE)).willSetStateTo("failed twice"));
        hackerRank.stubFor(get(urlPathEqualTo("/api/articles")).inScenario("flaky")
                .whenScenarioStateIs("failed twice")
                .willReturn(okJson(fixture("articles-wisnorcan.json"))));

        assertThat(client.fetchArticles("WisNorCan", 1).data()).hasSize(2);
    }

    @Test
    void givesUpAfterTwoRetries() {
        hackerRank.stubFor(get(urlPathEqualTo("/api/articles")).willReturn(aResponse().withStatus(503)));

        assertArticlesFailWith(HackerRankUnavailableException.class);

        hackerRank.verify(3, getRequestedFor(urlPathEqualTo("/api/articles")));
    }

    /** 20 ms, then 10 times as long. A constant backoff would need only 40 ms. */
    @Test
    void waitsLongerBeforeSecondRetry() {
        hackerRank.stubFor(get(urlPathEqualTo("/api/articles")).willReturn(aResponse().withStatus(429)));
        long start = System.nanoTime();

        assertArticlesFailWith(HackerRankUnavailableException.class);

        assertThat(Duration.ofNanos(System.nanoTime() - start)).isGreaterThanOrEqualTo(Duration.ofMillis(220));
    }

    @Test
    void doesNotRetryWhatWouldFailAgain() {
        hackerRank.stubFor(get(urlPathEqualTo("/api/articles")).willReturn(aResponse().withStatus(400)));

        assertArticlesFailWith(HackerRankResponseException.class);

        hackerRank.verify(1, getRequestedFor(urlPathEqualTo("/api/articles")));
    }

    /** Cancelling a call is an interrupt, so it only frees the thread if the HTTP client reacts to one. */
    @Test
    void stopsWaitingWhenInterrupted() throws InterruptedException {
        hackerRank.stubFor(get(urlPathEqualTo("/api/articles"))
                .willReturn(okJson("{}").withFixedDelay(10_000)));
        Thread caller = Thread.ofPlatform().start(() ->
                assertArticlesFailWith(HackerRankUnavailableException.class));
        Thread.sleep(300);

        caller.interrupt();

        assertThat(caller.join(Duration.ofSeconds(3))).as("call ended early").isTrue();
    }

    private void assertArticlesFailWith(Class<? extends HackerRankException> type) {
        assertThatExceptionOfType(type)
                .isThrownBy(() -> client.fetchArticles("epaga", 1))
                .withMessageContaining("/articles");
    }

    private static String fixture(String name) throws IOException {
        return new ClassPathResource("hackerrank/" + name).getContentAsString(StandardCharsets.UTF_8);
    }
}
