package com.loblaw.authorhistory.web;

import com.loblaw.authorhistory.exception.AuthorHistoryExecutionException;
import com.loblaw.authorhistory.exception.HistoryTimeoutException;
import com.loblaw.authorhistory.exception.HistoryUnavailableException;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Every error leaves as an RFC 9457 problem detail. The base class covers Spring's own exceptions.
 * Causes are logged and never sent to the caller, and neither is where our data comes from.
 */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler
    ProblemDetail handle(AuthorHistoryExecutionException e) {
        log.error("History could not be fetched", e);
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_GATEWAY, "The history could not be fetched. Try again later.");
    }

    @ExceptionHandler
    ProblemDetail handle(HistoryTimeoutException e) {
        log.warn("History timed out", e);
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.GATEWAY_TIMEOUT, "The history could not be fetched in time. Try again later.");
    }

    @ExceptionHandler
    ProblemDetail handle(HistoryUnavailableException e) {
        log.warn("History unavailable", e);
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.SERVICE_UNAVAILABLE, "The service is temporarily unavailable. Try again later.");
    }

    @ExceptionHandler
    ProblemDetail handle(Exception e) {
        log.error("Unexpected failure", e);
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred.");
    }

    /** Spring's default detail is only "Validation failure", so say which parameter was wrong and why. */
    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException e, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        String detail = e.getParameterValidationResults().stream()
                .flatMap(result -> result.getResolvableErrors().stream()
                        .map(error -> result.getMethodParameter().getParameterName() + " " + error.getDefaultMessage()))
                .collect(Collectors.joining(", "));
        return handleExceptionInternal(
                e, ProblemDetail.forStatusAndDetail(status, detail), headers, status, request);
    }
}
