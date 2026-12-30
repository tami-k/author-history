package com.loblaw.authorhistory.exception;

/** A call to the HackerRank API failed. The subclass says whether trying again could help. */
public abstract class HackerRankException extends RuntimeException {

    protected HackerRankException(String message) {
        super(message);
    }

    protected HackerRankException(String message, Throwable cause) {
        super(message, cause);
    }
}
