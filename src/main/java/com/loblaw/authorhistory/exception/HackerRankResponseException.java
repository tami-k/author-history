package com.loblaw.authorhistory.exception;

/** HackerRank rejected the call or sent a response we cannot use. Repeating the call would not help. */
public class HackerRankResponseException extends HackerRankException {

    public HackerRankResponseException(String message) {
        super(message);
    }

    public HackerRankResponseException(String message, Throwable cause) {
        super(message, cause);
    }
}
