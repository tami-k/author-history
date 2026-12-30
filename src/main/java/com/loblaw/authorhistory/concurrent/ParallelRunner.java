package com.loblaw.authorhistory.concurrent;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Runs calls in parallel on whichever executor it is given. */
public class ParallelRunner {

    private final ExecutorService executor;

    public ParallelRunner(ExecutorService executor) {
        this.executor = executor;
    }

    /**
     * Runs the calls in parallel and returns their results in the order given. The first failure is thrown at
     * once and cancels the rest. {@code invokeAll} would not do: it waits for every call, even after a failure.
     *
     * <p>However this method ends, calls that have not finished are cancelled: queued ones never start and running
     * ones are interrupted.
     *
     * @throws ExecutionException if a call fails. The cause is what the call threw.
     * @throws TimeoutException if the deadline passes first
     * @throws InterruptedException if interrupted while waiting
     * @throws RejectedExecutionException if the executor does not accept the calls, for example after shutdown
     */
    public <T> List<T> runAll(List<Callable<T>> calls, Deadline deadline)
            throws ExecutionException, TimeoutException, InterruptedException {
        CompletionService<T> completion = new ExecutorCompletionService<>(executor);
        List<Future<T>> futures = new ArrayList<>();
        try {
            for (Callable<T> call : calls) {
                futures.add(completion.submit(call));
            }
            for (int i = 0; i < calls.size(); i++) {
                Future<T> finished = completion.poll(deadline.remainingNanos(), TimeUnit.NANOSECONDS);
                if (finished == null) {
                    throw new TimeoutException("Deadline passed with " + (calls.size() - i) + " calls unfinished");
                }
                finished.get();
            }
            return futures.stream().map(Future::resultNow).toList();
        } finally {
            futures.forEach(future -> future.cancel(true));
        }
    }
}
