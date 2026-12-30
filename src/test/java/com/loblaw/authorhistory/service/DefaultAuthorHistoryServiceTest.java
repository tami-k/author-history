package com.loblaw.authorhistory.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.loblaw.authorhistory.client.HackerRankClient;
import com.loblaw.authorhistory.client.dto.Article;
import com.loblaw.authorhistory.client.dto.ArticleUser;
import com.loblaw.authorhistory.client.dto.PageResponse;
import com.loblaw.authorhistory.concurrent.ParallelRunner;
import com.loblaw.authorhistory.config.HackerRankProperties;
import com.loblaw.authorhistory.exception.AuthorHistoryExecutionException;
import com.loblaw.authorhistory.exception.HackerRankResponseException;
import com.loblaw.authorhistory.exception.HackerRankUnavailableException;
import com.loblaw.authorhistory.exception.HistoryTimeoutException;
import com.loblaw.authorhistory.exception.HistoryUnavailableException;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

@Timeout(value = 10, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class DefaultAuthorHistoryServiceTest {

    private static final String AUTHOR = "epaga";

    private final FakeClient client = new FakeClient();
    private final ExecutorService executor = Executors.newFixedThreadPool(10);
    private final AuthorHistoryService service = serviceWithDeadline(Duration.ofHours(1));

    @AfterEach
    void stopExecutor() {
        executor.shutdownNow();
    }

    @Test
    void returnsAboutThenTitlesInPageOrder() {
        client.about("about me");
        client.page(1, 3, titled("a"), titled("b"));
        client.page(2, 3, titled("c"));
        client.page(3, 3, titled("d"));

        assertThat(service.getAuthorHistory(AUTHOR)).containsExactly("about me", "a", "b", "c", "d");
        assertThat(client.requestedPages).containsExactlyInAnyOrder(1, 2, 3);
    }

    @Test
    void keepsPageOrderWhenPage3FinishesBeforePage2() {
        CountDownLatch page3Finished = new CountDownLatch(1);
        Queue<Integer> finishOrder = new ConcurrentLinkedQueue<>();
        client.about("about me");
        client.page(1, 3, titled("page 1"));
        client.page(2, () -> {
            await(page3Finished);
            finishOrder.add(2);
            return pageOf(2, 3, titled("page 2"));
        });
        client.page(3, () -> {
            finishOrder.add(3);
            page3Finished.countDown();
            return pageOf(3, 3, titled("page 3"));
        });

        assertThat(service.getAuthorHistory(AUTHOR)).containsExactly("about me", "page 1", "page 2", "page 3");
        assertThat(finishOrder).containsExactly(3, 2);
    }

    /** Each call waits for the other to start, so this would hang if they ran one after the other. */
    @Test
    void looksUpUserAndFirstPageAtTheSameTime() {
        CountDownLatch bothStarted = new CountDownLatch(2);
        client.user = () -> {
            meet(bothStarted);
            return Optional.of(new ArticleUser(AUTHOR, "about me"));
        };
        client.page(1, () -> {
            meet(bothStarted);
            return pageOf(1, 1, titled("a"));
        });

        assertThat(service.getAuthorHistory(AUTHOR)).containsExactly("about me", "a");
    }

    /** Hangs unless all remaining pages are in progress together. */
    @Test
    void fetchesRemainingPagesAtTheSameTime() {
        CountDownLatch allStarted = new CountDownLatch(3);
        client.page(1, 4, titled("page 1"));
        for (int i = 2; i <= 4; i++) {
            int page = i;
            client.page(page, () -> {
                meet(allStarted);
                return pageOf(page, 4, titled("page " + page));
            });
        }

        assertThat(service.getAuthorHistory(AUTHOR)).containsExactly("page 1", "page 2", "page 3", "page 4");
    }

    @Test
    void doesNotFetchSecondPageWhenThereIsOnlyOne() {
        client.about("about me");
        client.page(1, 1, titled("a"));

        assertThat(service.getAuthorHistory(AUTHOR)).containsExactly("about me", "a");
        assertThat(client.requestedPages).containsExactly(1);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t\n "})
    void leavesOutMissingAbout(String about) {
        client.about(about);
        client.page(1, 1, titled("a"));

        assertThat(service.getAuthorHistory(AUTHOR)).containsExactly("a");
    }

    @Test
    void stillReturnsTitlesWhenUserRecordIsMissing() {
        client.page(1, 1, titled("a"));

        assertThat(service.getAuthorHistory(AUTHOR)).containsExactly("a");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t\n "})
    void fallsBackToStoryTitleAndSkipsArticlesWithNeither(String missing) {
        client.about("about me");
        client.page(1, 1,
                new Article("title", "ignored story title"),
                new Article(missing, "story title"),
                new Article(missing, missing),
                titled("last"));

        assertThat(service.getAuthorHistory(AUTHOR))
                .containsExactly("about me", "title", "story title", "last");
    }

    @Test
    void returnsEmptyHistoryForUnknownAuthor() {
        client.page(1, 0);

        assertThat(service.getAuthorHistory(AUTHOR)).isEmpty();
        assertThat(client.requestedPages).containsExactly(1);
    }

    @Test
    void treatsNegativePageCountAsNoMorePages() {
        client.page(1, -5, titled("a"));

        assertThat(service.getAuthorHistory(AUTHOR)).containsExactly("a");
        assertThat(client.requestedPages).containsExactly(1);
    }

    /** Preparing a call for every one of these pages would use up the memory before the deadline applies. */
    @ParameterizedTest
    @ValueSource(ints = {1_001, Integer.MAX_VALUE})
    void failsCleanlyOnAbsurdPageCount(int totalPages) {
        client.page(1, totalPages, titled("a"));

        assertThatThrownBy(() -> service.getAuthorHistory(AUTHOR))
                .isInstanceOf(AuthorHistoryExecutionException.class)
                .hasMessageContaining(String.valueOf(totalPages));
        assertThat(client.requestedPages).containsExactly(1);
    }

    @Test
    void fetchesUpToThousandPages() {
        for (int page = 1; page <= 1_000; page++) {
            client.page(page, 1_000, titled("page " + page));
        }

        assertThat(service.getAuthorHistory(AUTHOR))
                .hasSize(1_000).startsWith("page 1", "page 2").endsWith("page 1000");
    }

    /** Page 2 never finishes by itself, so waiting for pages in order would hang here. */
    @Test
    void failsOnFirstFailureWithoutWaitingForSlowerPages() {
        RuntimeException failure = new HackerRankResponseException("page 3 failed");
        client.page(1, 3, titled("a"));
        client.page(2, () -> {
            await(new CountDownLatch(1));
            return null;
        });
        client.page(3, () -> {
            throw failure;
        });

        assertThatThrownBy(() -> service.getAuthorHistory(AUTHOR))
                .isInstanceOf(AuthorHistoryExecutionException.class).hasCause(failure);
    }

    @Test
    void failsWhenUserLookupFailsAndFetchesNoFurtherPages() {
        RuntimeException failure = new HackerRankUnavailableException("user lookup failed", null);
        client.user = () -> {
            throw failure;
        };
        client.page(1, 3, titled("a"));

        assertThatThrownBy(() -> service.getAuthorHistory(AUTHOR))
                .isInstanceOf(AuthorHistoryExecutionException.class).hasCause(failure);
        assertThat(client.requestedPages).doesNotContain(2, 3);
    }

    /** Page 1 uses up most of the deadline. If page 2 got a fresh one, this would take at least 1.6 s. */
    @Test
    void sharesOneDeadlineAcrossAllPages() {
        client.page(1, () -> {
            sleep(Duration.ofMillis(600));
            return pageOf(1, 2, titled("a"));
        });
        client.page(2, () -> {
            await(new CountDownLatch(1));
            return null;
        });
        long start = System.nanoTime();

        assertThatThrownBy(() -> serviceWithDeadline(Duration.ofSeconds(1)).getAuthorHistory(AUTHOR))
                .isInstanceOf(HistoryTimeoutException.class);
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofMillis(1500));
        assertThat(client.requestedPages).containsExactly(1, 2);
    }

    @Test
    void reportsHistoryUnavailableWhenInterrupted() {
        client.page(1, () -> {
            await(new CountDownLatch(1));
            return null;
        });
        Thread.currentThread().interrupt();

        assertThatThrownBy(() -> service.getAuthorHistory(AUTHOR)).isInstanceOf(HistoryUnavailableException.class);
        // Also clears the flag, so it does not leak into other tests.
        assertThat(Thread.interrupted()).as("interrupt flag restored").isTrue();
    }

    @Test
    void reportsHistoryUnavailableWhenShuttingDown() {
        executor.shutdown();

        assertThatThrownBy(() -> service.getAuthorHistory(AUTHOR)).isInstanceOf(HistoryUnavailableException.class);
    }

    private AuthorHistoryService serviceWithDeadline(Duration deadline) {
        return new DefaultAuthorHistoryService(client, new ParallelRunner(executor),
                new HackerRankProperties(URI.create("http://unused"), 10, deadline));
    }

    private static void sleep(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private static PageResponse<Article> pageOf(int page, int totalPages, Article... articles) {
        return new PageResponse<>(page, 10, articles.length, totalPages, List.of(articles));
    }

    private static Article titled(String title) {
        return new Article(title, null);
    }

    private static void meet(CountDownLatch latch) {
        latch.countDown();
        await(latch);
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A fake, not a mock, because the tests need to control when each concurrent call finishes. */
    private static class FakeClient implements HackerRankClient {

        final Queue<Integer> requestedPages = new ConcurrentLinkedQueue<>();
        private final Map<Integer, Supplier<PageResponse<Article>>> pages = new ConcurrentHashMap<>();
        volatile Supplier<Optional<ArticleUser>> user = Optional::empty;

        void about(String about) {
            user = () -> Optional.of(new ArticleUser(AUTHOR, about));
        }

        void page(int page, int totalPages, Article... articles) {
            page(page, () -> pageOf(page, totalPages, articles));
        }

        void page(int page, Supplier<PageResponse<Article>> response) {
            pages.put(page, response);
        }

        @Override
        public Optional<ArticleUser> findUser(String username) {
            assertThat(username).isEqualTo(AUTHOR);
            return user.get();
        }

        @Override
        public PageResponse<Article> fetchArticles(String author, int page) {
            assertThat(author).isEqualTo(AUTHOR);
            requestedPages.add(page);
            return pages.get(page).get();
        }
    }
}
