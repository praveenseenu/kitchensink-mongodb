package com.kitchensink.web;

import java.util.Map;
import java.util.TreeMap;

import com.kitchensink.member.EmailAlreadyRegisteredException;
import com.kitchensink.member.InvalidCursorException;
import com.kitchensink.member.MemberNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Turns exceptions from the REST API into the legacy error format: {@code {"<field>": "<message>"}}
 * for problems with a field, {@code {"error": "<message>"}} for everything else. Unexpected errors
 * are logged in full but never described to the client.
 */
@RestControllerAdvice(assignableTypes = {MemberRestController.class, MemberRestControllerV2.class})
public class RestExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(RestExceptionHandler.class);

    @ExceptionHandler(EmailAlreadyRegisteredException.class)
    ResponseEntity<Object> emailTaken(EmailAlreadyRegisteredException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("email", e.getMessage()));
    }

    @ExceptionHandler(MemberNotFoundException.class)
    ResponseEntity<Object> notFound(MemberNotFoundException e) {
        return error(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(InvalidCursorException.class)
    ResponseEntity<Object> invalidCursor(InvalidCursorException e) {
        return error(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(DataAccessResourceFailureException.class)
    ResponseEntity<Object> databaseUnavailable(DataAccessResourceFailureException e) {
        log.error("MongoDB is unavailable", e);
        return error(HttpStatus.SERVICE_UNAVAILABLE, "Service temporarily unavailable");
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Object> unexpected(Exception e) {
        log.error("Unexpected error", e);
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected error");
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException e,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        // One message per field, as before. Picking the alphabetically first makes it predictable;
        // the legacy app returned whichever one a HashSet happened to yield last.
        Map<String, String> errors = new TreeMap<>();
        e.getFieldErrors().forEach(error -> errors.merge(error.getField(), error.getDefaultMessage(),
                (a, b) -> a.compareTo(b) <= 0 ? a : b));
        return ResponseEntity.badRequest().body(errors);
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException e,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return error(HttpStatus.BAD_REQUEST, "Request body is missing or is not valid JSON");
    }

    /** A page size that is not a number is a bad request; an id too large for a long cannot exist. */
    @Override
    protected ResponseEntity<Object> handleTypeMismatch(TypeMismatchException e, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        return "size".equals(e.getPropertyName())
                ? error(HttpStatus.BAD_REQUEST, "size must be a number")
                : error(HttpStatus.NOT_FOUND, "Member not found");
    }

    private static ResponseEntity<Object> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(Map.of("error", message));
    }
}
