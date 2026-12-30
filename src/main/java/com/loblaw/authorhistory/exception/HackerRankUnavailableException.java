package com.loblaw.authorhistory.exception;

/** HackerRank could not be reached, timed out, or answered 5xx or 429. The same call may succeed later. */
public class HackerRankUnavailableException extends HackerRankException {

    public HackerRankUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
