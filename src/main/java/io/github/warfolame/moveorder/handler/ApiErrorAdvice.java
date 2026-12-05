package io.github.warfolame.moveorder.handler;

import io.github.warfolame.moveorder.domain.DownstreamRejected;
import io.github.warfolame.moveorder.domain.DownstreamUnavailable;
import io.github.warfolame.moveorder.domain.DuplicateMoveOrder;
import io.github.warfolame.moveorder.domain.MoveOrderNotFound;
import io.github.warfolame.moveorder.domain.TransitionNotAllowed;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * The one place that turns exceptions from controllers into HTTP status codes and an {@link ErrorBody}.
 * Domain exceptions know nothing about HTTP; only this class knows 400, 401, 403, 404, 409, 422 and 503.
 * The 401 and 403 of the filter chain never reach a controller: {@link SecurityErrors} writes those.
 * The {@code correlationId} of every body is the one {@link CorrelationFilter} chose; this class mints none.
 */
@RestControllerAdvice
public class ApiErrorAdvice {

    /** One text for "no such user" and "wrong password": a different one would tell which names exist. */
    static final String BAD_LOGIN = "bad username or password";

    private static final Logger log = LoggerFactory.getLogger(ApiErrorAdvice.class);

    /** {@code @Valid} failed: name each field, then the rule ("title must not be blank"). */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ErrorBody> invalidField(MethodArgumentNotValidException e) {
        String message = e.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField() + " " + error.getDefaultMessage())
                .sorted()
                .collect(Collectors.joining("; "));
        return error(HttpStatus.BAD_REQUEST, "VALIDATION", message);
    }

    /** The path id does not parse as a UUID. 404 stays for a UUID that parses and is missing. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ErrorBody> notAUuid(MethodArgumentTypeMismatchException e) {
        return error(HttpStatus.BAD_REQUEST, "VALIDATION", e.getName() + " must be a UUID");
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ErrorBody> notJson(HttpMessageNotReadableException e) {
        return error(HttpStatus.BAD_REQUEST, "VALIDATION", "body must be JSON");
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    ResponseEntity<ErrorBody> wrongContentType(HttpMediaTypeNotSupportedException e) {
        return error(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED", "Content-Type must be application/json");
    }

    @ExceptionHandler(MoveOrderNotFound.class)
    ResponseEntity<ErrorBody> notFound(MoveOrderNotFound e) {
        return error(HttpStatus.NOT_FOUND, "NOT_FOUND", e.getMessage());
    }

    /** The status table or the deposit rule refuses the change, e.g. REQUESTED -> COMPLETED. The row stays. */
    @ExceptionHandler(TransitionNotAllowed.class)
    ResponseEntity<ErrorBody> transitionNotAllowed(TransitionNotAllowed e) {
        return error(HttpStatus.CONFLICT, "INVALID_TRANSITION", e.getMessage());
    }

    /** Login only: unknown user or wrong password. {@code BadCredentialsException} for both. */
    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<ErrorBody> badLogin(AuthenticationException e) {
        log.info("login refused");
        return error(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", BAD_LOGIN);
    }

    /**
     * The second lock: {@code @PreAuthorize} on the service said no. The URL rule normally stops
     * the call first; if a new endpoint ever forgets it, this is still a 403, not a 500.
     */
    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ErrorBody> notAllowed(AccessDeniedException e) {
        return error(HttpStatus.FORBIDDEN, "FORBIDDEN", SecurityErrors.NOT_ALLOWED);
    }

    /**
     * Lab 6: the payment provider did not answer in time, or answered 429 / 5xx. Settling is required
     * before COMPLETED, so the order was not completed: the row is still IN_PROGRESS. Try later.
     */
    @ExceptionHandler(DownstreamUnavailable.class)
    ResponseEntity<ErrorBody> downstreamUnavailable(DownstreamUnavailable e) {
        return error(HttpStatus.SERVICE_UNAVAILABLE, "DOWNSTREAM", "downstream unavailable");
    }

    /** Lab 6: the payment provider refused the settlement (a 4xx). The row is still IN_PROGRESS. */
    @ExceptionHandler(DownstreamRejected.class)
    ResponseEntity<ErrorBody> downstreamRejected(DownstreamRejected e) {
        return error(HttpStatus.UNPROCESSABLE_CONTENT, "DOWNSTREAM_REJECTED", "downstream rejected the request");
    }

    /** The Lab 3 duplicate, now visible to the caller. The first order stays stored. */
    @ExceptionHandler(DuplicateMoveOrder.class)
    ResponseEntity<ErrorBody> duplicate(DuplicateMoveOrder e) {
        return error(HttpStatus.CONFLICT, "DUPLICATE", e.getMessage());
    }

    /** A path no controller serves, e.g. {@code /api/v1/nothing}. */
    @ExceptionHandler(NoResourceFoundException.class)
    ResponseEntity<ErrorBody> noSuchPath(NoResourceFoundException e) {
        return error(HttpStatus.NOT_FOUND, "NOT_FOUND", "no such path");
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<ErrorBody> wrongMethod(HttpRequestMethodNotSupportedException e) {
        return error(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED", e.getMethod() + " is not allowed here");
    }

    /** A bug nobody mapped. The details go to the log, never into the body. */
    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorBody> unexpected(Exception e) {
        log.error("unexpected error", e);
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL", "unexpected error");
    }

    /** The response header {@code X-Correlation-Id} is already set by {@link CorrelationFilter}. */
    private static ResponseEntity<ErrorBody> error(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status).body(new ErrorBody(code, message, correlation()));
    }

    /** The id {@link CorrelationFilter} chose for this request, read from the MDC. */
    static String correlation() {
        return CorrelationFilter.current();
    }
}
