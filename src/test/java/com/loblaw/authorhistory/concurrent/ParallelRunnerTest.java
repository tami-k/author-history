package com.loblaw.authorhistory.concurrent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(value = 10, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ParallelRunnerTest {

    private static final Deadline FAR_AWAY = Deadline.after(Duration.ofHours(1));

    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final ParallelRunner runner = new ParallelRunner(executor);

    @AfterEach
    void stopExecutor() {
        executor.shutdownNow();
    }

    /** The first call waits for the second, so this also hangs unless they run in parallel. */
    @Test
    void returnsResultsInGivenOrderWhateverFinishesFirst() throws Exception {
        CountDownLatch secondFinished = new CountDownLatch(1);

        List<String> results = runner.runAll(List.of(
                () -> {
                    secondFinished.await();
                    return "first";
                },
                () -> {
                    secondFinished.countDown();
                    return "second";
                }), FAR_AWAY);

        assertThat(results).containsExactly("first", "second");
    }

    @Test
    void returnsNothingForNoCalls() throws Exception {
        assertThat(runner.runAll(List.of(), FAR_AWAY)).isEmpty();
    }

    @Test
    void throwsFirstFailureAtOnceAndInterruptsOtherCalls() throws InterruptedException {
        Exception failure = new Exception("boom");
        CountDownLatch slowCallStarted = new CountDownLatch(1);
        CountDownLatch slowCallInterrupted = new CountDownLatch(1);

        assertThatThrownBy(() -> runner.runAll(List.of(
                () -> {
                    slowCallStarted.countDown();
                    blockUntilInterrupted();
                    slowCallInterrupted.countDown();
                    return null;
                },
                () -> {
                    slowCallStarted.await();
                    throw failure;
                }), FAR_AWAY)).isInstanceOf(ExecutionException.class).hasCause(failure);

        assertThat(slowCallInterrupted.await(5, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void givesUpAtDeadlineAndInterruptsUnfinishedCalls() throws InterruptedException {
        CountDownLatch slowCallInterrupted = new CountDownLatch(1);

        assertThatThrownBy(() -> runner.runAll(List.of(
                () -> "fast",
                () -> {
                    blockUntilInterrupted();
                    slowCallInterrupted.countDown();
                    return null;
                }), Deadline.after(Duration.ofMillis(200))))
                .isInstanceOf(TimeoutException.class)
                .hasMessageContaining("1 calls unfinished");

        assertThat(slowCallInterrupted.await(5, TimeUnit.SECONDS)).isTrue();
    }

    /** With one thread, the second call is still queued when the waiting thread is interrupted. */
    @Test
    void givesUpWhenInterruptedAndNeverStartsQueuedCalls() throws Exception {
        CountDownLatch firstCallStarted = new CountDownLatch(1);
        CountDownLatch runEnded = new CountDownLatch(1);
        AtomicBoolean queuedCallRan = new AtomicBoolean();

        try (ExecutorService oneThread = Executors.newFixedThreadPool(1)) {
            FutureTask<List<Boolean>> run = new FutureTask<>(() -> new ParallelRunner(oneThread).runAll(List.of(
                    () -> {
                        firstCallStarted.countDown();
                        blockUntilInterrupted();
                        runEnded.await();
                        return true;
                    },
                    () -> {
                        queuedCallRan.set(true);
                        return true;
                    }), FAR_AWAY));
            Thread caller = Thread.ofPlatform().start(run);
            firstCallStarted.await();
            caller.interrupt();

            assertThatThrownBy(run::get).hasCauseInstanceOf(InterruptedException.class);
            runEnded.countDown();
        }

        // Closing the executor ran everything still queued, so the second call would have run by now.
        assertThat(queuedCallRan).isFalse();
    }

    @Test
    void refusesCallsWhenExecutorIsShutDown() {
        executor.shutdown();

        assertThatThrownBy(() -> runner.runAll(List.of(() -> "late"), FAR_AWAY))
                .isInstanceOf(RejectedExecutionException.class);
    }

    private static void blockUntilInterrupted() {
        try {
            new CountDownLatch(1).await();
        } catch (InterruptedException e) {
            // Expected: this is how a call gets cancelled.
        }
    }
}
