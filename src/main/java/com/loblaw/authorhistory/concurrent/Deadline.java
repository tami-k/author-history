package com.loblaw.authorhistory.concurrent;

import java.time.Duration;

/** A fixed point in time, so that several steps can share one time limit. */
public record Deadline(long nanoTime) {

    public static Deadline after(Duration duration) {
        return new Deadline(System.nanoTime() + duration.toNanos());
    }

    /** Zero or negative once the deadline has passed. */
    long remainingNanos() {
        return nanoTime - System.nanoTime();
    }
}
