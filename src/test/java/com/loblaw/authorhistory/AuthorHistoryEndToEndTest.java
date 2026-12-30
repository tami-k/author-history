package com.loblaw.authorhistory;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.temporaryRedirect;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.client.MappingBuilder;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.client.RestTestClient;

/** The whole application over real HTTP. Only HackerRank is replaced, by a stub. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "hackerrank.overall-deadline=2s",
        "hackerrank.retry.initial-backoff=10ms",
        "hackerrank.retry.backoff-jitter=0ms",
        // Longer than the deadline, so that a hanging call runs into the deadline first.
        "spring.http.clients.read-timeout=20s"
})
@AutoConfigureRestTestClient
class AuthorHistoryEndToEndTest {

    private static final String AUTHOR = "epaga";

    @RegisterExtension
    static final WireMockExtension hackerRank =
            WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    @DynamicPropertySource
    static void pointApplicationAtStub(DynamicPropertyRegistry registry) {
        registry.add("hackerrank.base-url", () -> hackerRank.baseUrl() + "/api");
    }

    @Autowired
    RestTestClient api;

    @Value("${local.server.port}")
    int port;

    @Test
    void combinesAboutAndTitlesOfAllPagesInOrder() {
        hackerRank.stubFor(user().willReturn(page(1, 1, """
                {"username": "epaga", "about": "Developer<p><script>alert(1)</script>"}""")));
        hackerRank.stubFor(articles(1).willReturn(page(1, 3, """
                {"title": "page 1", "story_title": "ignored"}, {"title": null, "story_title": "page 1 story"}""")));
        // Slow, so that page 3 arrives first.
        hackerRank.stubFor(articles(2).willReturn(page(2, 3, """
                {"title": "page 2", "story_title": null}, {"title": " ", "story_title": ""}""").withFixedDelay(300)));
        hackerRank.stubFor(articles(3).willReturn(page(3, 3, """
                {"title": "", "story_title": "page 3 story"}""")));

        history(AUTHOR)
                .expectStatus().isOk()
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_JSON)
                .expectBody().json("""
                        ["Developer<p><script>alert(1)</script>", "page 1", "page 1 story", "page 2", "page 3 story"]
                        """, JsonCompareMode.STRICT);
    }

    @Test
    void returnsEmptyListForUnknownAuthor() {
        hackerRank.stubFor(get(anyUrl()).willReturn(page(1, 0, "")));

        history("nobody")
                .expectStatus().isOk()
                .expectBody().json("[]", JsonCompareMode.STRICT);
    }

    @ParameterizedTest
    @ValueSource(strings = {"a&page=2 +é", "a;b", "100%", "{x}", "😀", "a\nb", " epaga "})
    void passesAuthorWithReservedCharactersThroughUnchanged(String author) {
        hackerRank.stubFor(get(urlPathEqualTo("/api/article_users")).withQueryParam("username", equalTo(author))
                .willReturn(page(1, 1, """
                        {"username": "x", "about": "found"}""")));
        hackerRank.stubFor(get(urlPathEqualTo("/api/articles")).withQueryParam("author", equalTo(author))
                .withQueryParam("page", equalTo("1"))
                .willReturn(page(1, 0, "")));

        history(author)
                .expectStatus().isOk()
                .expectBody().json("[\"found\"]", JsonCompareMode.STRICT);
    }

    @Test
    void rejectsBlankAuthorWithoutCallingHackerRank() {
        expectProblem(history(" "), 400, "author must not be blank");

        hackerRank.verify(0, getRequestedFor(anyUrl()));
    }

    /** Tomcat rejects these before they reach our code, so there is no problem detail. */
    @ParameterizedTest
    @ValueSource(strings = {"a%2Fb", "a%5Cb", "a%00b", "a%zz", "TOO_LONG"})
    void rejectsMalformedUrlWithoutRevealingServerOrSource(String author) throws IOException {
        String response = rawGet("/authors/" + author.replace("TOO_LONG", "a".repeat(9000)) + "/history");

        assertThat(response).startsWith("HTTP/1.1 4")
                .doesNotContainIgnoringCase("apache")
                .doesNotContainIgnoringCase("hackerrank");
        hackerRank.verify(0, getRequestedFor(anyUrl()));
    }

    /** Documents Spring's default: what follows an unencoded semicolon is a path parameter, not part of the name. */
    @Test
    void ignoresPathParameterAfterUnencodedSemicolon() throws IOException {
        hackerRank.stubFor(get(anyUrl()).willReturn(page(1, 0, "")));

        assertThat(rawGet("/authors/a;b/history")).startsWith("HTTP/1.1 200");

        hackerRank.verify(getRequestedFor(urlPathEqualTo("/api/articles")).withQueryParam("author", equalTo("a")));
    }

    @Test
    void doesNotMixUpParallelRequests() throws Exception {
        List<String> authors = IntStream.range(0, 20).mapToObj(i -> "author" + i).toList();
        for (String author : authors) {
            hackerRank.stubFor(get(urlPathEqualTo("/api/article_users")).withQueryParam("username", equalTo(author))
                    .willReturn(page(1, 1, "{\"about\": \"%s\"}".formatted(author))));
            for (int page = 1; page <= 3; page++) {
                hackerRank.stubFor(get(urlPathEqualTo("/api/articles")).withQueryParam("author", equalTo(author))
                        .withQueryParam("page", equalTo(String.valueOf(page)))
                        .willReturn(page(page, 3, "{\"title\": \"%s-%d\"}".formatted(author, page))));
            }
        }

        try (ExecutorService callers = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> requests = authors.stream().<Future<?>>map(author -> callers.submit(() -> history(author)
                    .expectStatus().isOk()
                    .expectBody().json("[\"%1$s\", \"%1$s-1\", \"%1$s-2\", \"%1$s-3\"]".formatted(author),
                            JsonCompareMode.STRICT))).toList();
            for (Future<?> request : requests) {
                request.get();
            }
        }
    }

    @Test
    void recoversWhenRateLimitedOnce() {
        hackerRank.stubFor(user().willReturn(page(1, 0, "")));
        hackerRank.stubFor(articles(1).inScenario("rate limit").whenScenarioStateIs(Scenario.STARTED)
                .willReturn(aResponse().withStatus(429)).willSetStateTo("over"));
        hackerRank.stubFor(articles(1).inScenario("rate limit").whenScenarioStateIs("over")
                .willReturn(page(1, 1, """
                        {"title": "a", "story_title": null}""")));

        history(AUTHOR)
                .expectStatus().isOk()
                .expectBody().json("[\"a\"]", JsonCompareMode.STRICT);
    }

    @Test
    void reportsBadGatewayInsteadOfPartialHistoryWhenOnePageKeepsFailing() {
        hackerRank.stubFor(user().willReturn(page(1, 0, "")));
        hackerRank.stubFor(articles(1).willReturn(page(1, 3, """
                {"title": "a", "story_title": null}""")));
        hackerRank.stubFor(articles(2).willReturn(aResponse().withStatus(503)));
        hackerRank.stubFor(articles(3).willReturn(page(3, 3, """
                {"title": "c", "story_title": null}""")));

        expectProblem(history(AUTHOR), 502, "The history could not be fetched. Try again later.");

        hackerRank.verify(3, getRequestedFor(urlPathEqualTo("/api/articles")).withQueryParam("page", equalTo("2")));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"unexpected\": true}",
            "{\"page\": 1, \"per_page\": 10, \"total\": 1, \"total_pages\": 1, \"data\": [null]}"
    })
    void reportsBadGatewayForUnusableResponse(String body) {
        hackerRank.stubFor(get(anyUrl()).willReturn(okJson(body)));

        expectProblem(history(AUTHOR), 502, "The history could not be fetched. Try again later.");
    }

    @Test
    void reportsGatewayTimeoutWhenDeadlinePasses() {
        hackerRank.stubFor(user().willReturn(page(1, 0, "")));
        hackerRank.stubFor(articles(1).willReturn(page(1, 1, "").withFixedDelay(10_000)));

        expectProblem(history(AUTHOR), 504, "The history could not be fetched in time. Try again later.");
    }

    @Test
    void reportsBadGatewayForAbsurdPageCount() {
        hackerRank.stubFor(user().willReturn(page(1, 0, "")));
        hackerRank.stubFor(articles(1).willReturn(page(1, Integer.MAX_VALUE, "")));

        expectProblem(history(AUTHOR), 502, "The history could not be fetched. Try again later.");
    }

    /** 1,000 pages at 50 ms on 10 threads need 5 s, more than the deadline. */
    @Test
    void recoversAfterAuthorWithTooManyPagesForTheDeadline() {
        hackerRank.stubFor(user().willReturn(page(1, 0, "")));
        hackerRank.stubFor(get(urlPathEqualTo("/api/articles")).willReturn(page(1, 1_000, "").withFixedDelay(50)));

        expectProblem(history(AUTHOR), 504, "The history could not be fetched in time. Try again later.");

        hackerRank.stubFor(get(anyUrl()).willReturn(page(1, 0, "")));
        history("next").expectStatus().isOk();
    }

    /** Documents the HTTP client's default. */
    @Test
    void followsRedirectFromHackerRank() {
        hackerRank.stubFor(user().willReturn(page(1, 0, "")));
        hackerRank.stubFor(articles(1).willReturn(temporaryRedirect("/moved")));
        hackerRank.stubFor(get("/moved").willReturn(page(1, 1, "{\"title\": \"moved\"}")));

        history(AUTHOR).expectStatus().isOk().expectBody().json("[\"moved\"]", JsonCompareMode.STRICT);
    }

    /** For URLs that an HTTP client would refuse to send. */
    private String rawGet(String path) throws IOException {
        try (Socket socket = new Socket("localhost", port)) {
            socket.getOutputStream().write("GET %s HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n"
                    .formatted(path).getBytes(StandardCharsets.US_ASCII));
            return new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private RestTestClient.ResponseSpec history(String author) {
        return api.get().uri("/authors/{author}/history", author).exchange();
    }

    private static void expectProblem(RestTestClient.ResponseSpec response, int status, String detail) {
        response.expectStatus().isEqualTo(status)
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.status").isEqualTo(status)
                .jsonPath("$.detail").isEqualTo(detail)
                // Callers must not learn where our data comes from.
                .consumeWith(result -> assertThat(new String(result.getResponseBodyContent(), StandardCharsets.UTF_8))
                        .doesNotContainIgnoringCase("hackerrank"));
    }

    private static MappingBuilder user() {
        return get(urlPathEqualTo("/api/article_users")).withQueryParam("username", equalTo(AUTHOR));
    }

    private static MappingBuilder articles(int page) {
        return get(urlPathEqualTo("/api/articles"))
                .withQueryParam("author", equalTo(AUTHOR))
                .withQueryParam("page", equalTo(String.valueOf(page)));
    }

    private static ResponseDefinitionBuilder page(int page, int totalPages, String data) {
        return okJson("""
                {"page": %d, "per_page": 10, "total": 21, "total_pages": %d, "data": [%s]}
                """.formatted(page, totalPages, data));
    }
}
