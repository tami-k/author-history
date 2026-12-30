package com.loblaw.authorhistory.client;

import com.loblaw.authorhistory.client.dto.Article;
import com.loblaw.authorhistory.client.dto.ArticleUser;
import com.loblaw.authorhistory.client.dto.PageResponse;
import com.loblaw.authorhistory.exception.HackerRankResponseException;
import com.loblaw.authorhistory.exception.HackerRankUnavailableException;
import java.util.Optional;

/** Each method makes one logical call to the HackerRank API. Walking the pages is the caller's job. */
public interface HackerRankClient {

    /**
     * Returns empty if the user is unknown: upstream answers 200 with no data, not 404.
     *
     * @throws HackerRankUnavailableException if HackerRank cannot be reached, times out or answers 5xx or 429,
     *         even after retrying
     * @throws HackerRankResponseException if HackerRank rejects the call or its response is unusable
     */
    Optional<ArticleUser> findUser(String username)
            throws HackerRankUnavailableException, HackerRankResponseException;

    /**
     * @param page 1-based; upstream rejects anything lower with 400
     * @throws HackerRankUnavailableException if HackerRank cannot be reached, times out or answers 5xx or 429,
     *         even after retrying
     * @throws HackerRankResponseException if HackerRank rejects the call or its response is unusable
     */
    PageResponse<Article> fetchArticles(String author, int page)
            throws HackerRankUnavailableException, HackerRankResponseException;
}
