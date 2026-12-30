package com.loblaw.authorhistory.client;

import com.loblaw.authorhistory.client.dto.Article;
import com.loblaw.authorhistory.client.dto.ArticleUser;
import com.loblaw.authorhistory.client.dto.PageResponse;
import com.loblaw.authorhistory.config.HackerRankProperties;
import com.loblaw.authorhistory.exception.HackerRankException;
import com.loblaw.authorhistory.exception.HackerRankResponseException;
import com.loblaw.authorhistory.exception.HackerRankUnavailableException;
import java.io.IOException;
import java.util.Optional;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/** Retries, with exponential backoff, only what may succeed on a second try. */
@Component
@Retryable(
        includes = HackerRankUnavailableException.class,
        maxRetriesString = "${hackerrank.retry.max-retries}",
        delayString = "${hackerrank.retry.initial-backoff}",
        multiplierString = "${hackerrank.retry.backoff-multiplier}",
        jitterString = "${hackerrank.retry.backoff-jitter}")
class RestHackerRankClient implements HackerRankClient {

    private static final ParameterizedTypeReference<PageResponse<ArticleUser>> USER_PAGE =
            new ParameterizedTypeReference<>() {
            };
    private static final ParameterizedTypeReference<PageResponse<Article>> ARTICLE_PAGE =
            new ParameterizedTypeReference<>() {
            };

    private final RestClient restClient;

    RestHackerRankClient(RestClient.Builder builder, HackerRankProperties properties) {
        this.restClient = builder.baseUrl(properties.baseUrl()).build();
    }

    @Override
    public Optional<ArticleUser> findUser(String username) {
        return get(USER_PAGE, "/article_users?username={username}", username).data().stream().findFirst();
    }

    @Override
    public PageResponse<Article> fetchArticles(String author, int page) {
        return get(ARTICLE_PAGE, "/articles?author={author}&page={page}", author, page);
    }

    /** Values go in as template variables so that RestClient encodes them: an author may contain '&'. */
    private <T> PageResponse<T> get(
            ParameterizedTypeReference<PageResponse<T>> type, String uriTemplate, Object... uriVariables) {
        PageResponse<T> response;
        try {
            response = restClient.get().uri(uriTemplate, uriVariables).retrieve().body(type);
        } catch (RestClientException e) {
            throw translate(e, uriTemplate);
        }
        if (response == null || response.data() == null) {
            throw new HackerRankResponseException("HackerRank response has no data: " + uriTemplate);
        }
        return response;
    }

    private static HackerRankException translate(RestClientException e, String uriTemplate) {
        return isTransient(e)
                ? new HackerRankUnavailableException("HackerRank is unavailable: " + uriTemplate, e)
                : new HackerRankResponseException("HackerRank gave an unusable response: " + uriTemplate, e);
    }

    private static boolean isTransient(RestClientException e) {
        if (e instanceof RestClientResponseException response) {
            HttpStatusCode status = response.getStatusCode();
            return status.is5xxServerError() || status.isSameCodeAs(HttpStatus.TOO_MANY_REQUESTS);
        }
        // The first is a failure to connect or get a response, the second a connection lost mid-body.
        return e instanceof ResourceAccessException || e.getMostSpecificCause() instanceof IOException;
    }
}
