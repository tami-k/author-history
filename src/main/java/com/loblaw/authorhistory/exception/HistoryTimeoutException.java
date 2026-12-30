package com.loblaw.authorhistory.exception;

/** A history could not be put together before the overall deadline. */
public class HistoryTimeoutException extends RuntimeException {

    public HistoryTimeoutException(String message, Throwable cause) {
        super(message, cause);
    }
}
