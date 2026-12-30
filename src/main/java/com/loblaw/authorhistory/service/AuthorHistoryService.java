package com.loblaw.authorhistory.service;

import com.loblaw.authorhistory.exception.AuthorHistoryExecutionException;
import com.loblaw.authorhistory.exception.HistoryTimeoutException;
import com.loblaw.authorhistory.exception.HistoryUnavailableException;
import java.util.List;

public interface AuthorHistoryService {

    /**
     * Returns the author's {@code about} text, when there is one, followed by the titles of all their
     * articles in their original order. The result is always complete: if any part cannot be fetched this
     * throws, because a list of strings gives the caller no way to tell a partial result from a full one.
     *
     * @return the history, or an empty list if the author is unknown
     * @throws AuthorHistoryExecutionException if any part of the history cannot be fetched
     * @throws HistoryTimeoutException if the history is not complete before the overall deadline
     * @throws HistoryUnavailableException if this service is shutting down
     */
    List<String> getAuthorHistory(String author)
            throws AuthorHistoryExecutionException, HistoryTimeoutException, HistoryUnavailableException;
}
