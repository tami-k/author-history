package com.loblaw.authorhistory.exception;

/** This service had to give up on a history itself, for example because it is shutting down. */
public class HistoryUnavailableException extends RuntimeException {

    public HistoryUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
