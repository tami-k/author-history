package com.loblaw.authorhistory.exception;

/** The history could not be fetched: a call failed, or what it returned cannot be used. */
public class AuthorHistoryExecutionException extends RuntimeException {

    public AuthorHistoryExecutionException(String message) {
        super(message);
    }

    public AuthorHistoryExecutionException(String message, Throwable cause) {
        super(message, cause);
    }
}
