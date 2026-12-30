package com.loblaw.authorhistory.service;

import com.loblaw.authorhistory.client.HackerRankClient;
import com.loblaw.authorhistory.client.dto.Article;
import com.loblaw.authorhistory.client.dto.ArticleUser;
import com.loblaw.authorhistory.client.dto.PageResponse;
import com.loblaw.authorhistory.concurrent.Deadline;
import com.loblaw.authorhistory.concurrent.ParallelRunner;
import com.loblaw.authorhistory.config.HackerRankProperties;
import com.loblaw.authorhistory.exception.AuthorHistoryExecutionException;
import com.loblaw.authorhistory.exception.HistoryTimeoutException;
import com.loblaw.authorhistory.exception.HistoryUnavailableException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
class DefaultAuthorHistoryService implements AuthorHistoryService {

    private static final int FIRST_PAGE = 1;
    /** Far more than any real author has. A wrong page count must not be able to use up our memory. */
    private static final int MAX_PAGES = 1_000;

    private final HackerRankClient client;
    private final ParallelRunner parallelRunner;
    private final Duration overallDeadline;

    DefaultAuthorHistoryService(
            HackerRankClient client, ParallelRunner parallelRunner, HackerRankProperties properties) {
        this.client = client;
        this.parallelRunner = parallelRunner;
        this.overallDeadline = properties.overallDeadline();
    }

    @Override
    public List<String> getAuthorHistory(String author)
            throws AuthorHistoryExecutionException, HistoryTimeoutException, HistoryUnavailableException {
        Deadline deadline = Deadline.after(overallDeadline);
        List<Section> aboutAndFirstPage = runAll(List.of(
                () -> fetchAbout(author),
                () -> fetchTitles(author, FIRST_PAGE)), deadline);

        int totalPages = aboutAndFirstPage.getLast().totalPages();
        if (totalPages > MAX_PAGES) {
            throw new AuthorHistoryExecutionException("Page count is not plausible: " + totalPages);
        }

        List<Callable<Section>> remainingPages = new ArrayList<>();
        for (int i = FIRST_PAGE + 1; i <= totalPages; i++) {
            int page = i;
            remainingPages.add(() -> fetchTitles(author, page));
        }

        return Stream.concat(aboutAndFirstPage.stream(), runAll(remainingPages, deadline).stream())
                .flatMap(section -> section.entries().stream())
                .toList();
    }

    /** Runs the calls and turns everything that can go wrong into this service's own exceptions. */
    private List<Section> runAll(List<Callable<Section>> calls, Deadline deadline)
            throws AuthorHistoryExecutionException, HistoryTimeoutException, HistoryUnavailableException {
        try {
            return parallelRunner.runAll(calls, deadline);
        } catch (ExecutionException e) {
            throw new AuthorHistoryExecutionException("A call for the history failed", e.getCause());
        } catch (TimeoutException e) {
            throw new HistoryTimeoutException("History not complete within " + overallDeadline, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new HistoryUnavailableException("Interrupted while fetching the history", e);
        } catch (RejectedExecutionException e) {
            throw new HistoryUnavailableException("Shutting down, not accepting new calls", e);
        }
    }

    /** What one call adds to the history. */
    private record Section(List<String> entries, int totalPages) {
    }

    private Section fetchAbout(String author) {
        return new Section(
                client.findUser(author).map(ArticleUser::about).filter(StringUtils::hasText).stream().toList(), 0);
    }

    private Section fetchTitles(String author, int page) {
        PageResponse<Article> response = client.fetchArticles(author, page);
        return new Section(
                response.data().stream()
                        .map(Article::displayTitle)
                        .flatMap(Optional::stream)
                        .toList(),
                response.totalPages());
    }
}
