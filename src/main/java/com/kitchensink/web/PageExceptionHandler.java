package com.kitchensink.web;

import java.io.IOException;

import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;

/**
 * The web pages' counterpart of {@link RestExceptionHandler}: an outage is a 503, not a bug. Any
 * other unexpected error becomes a 500, and both show the error page without internal details.
 */
@ControllerAdvice(assignableTypes = {MemberPageController.class, BehindTheScenesController.class})
class PageExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(PageExceptionHandler.class);

    @ExceptionHandler(DataAccessResourceFailureException.class)
    void databaseUnavailable(DataAccessResourceFailureException e, HttpServletResponse response) throws IOException {
        log.error("MongoDB is unavailable", e);
        response.sendError(HttpStatus.SERVICE_UNAVAILABLE.value());
    }
}
