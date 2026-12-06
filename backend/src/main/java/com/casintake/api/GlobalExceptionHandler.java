package com.casintake.api;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Converts all exceptions thrown by API controllers into the uniform
 * {@link ApiError} JSON shape.
 * Stack traces are never included in the response body.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(DocumentNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ApiError handleNotFound(DocumentNotFoundException e, HttpServletRequest req) {
        return new ApiError(404, "Not Found", e.getMessage(), req.getRequestURI());
    }

    @ExceptionHandler(InvalidDocumentIdException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiError handleBadRequest(InvalidDocumentIdException e, HttpServletRequest req) {
        return new ApiError(400, "Bad Request", e.getMessage(), req.getRequestURI());
    }

    @ExceptionHandler(Exception.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public ApiError handleUnexpected(Exception e, HttpServletRequest req) {
        log.error("Unhandled exception for {}", req.getRequestURI(), e);
        return new ApiError(500, "Internal Server Error",
                "An unexpected error occurred.", req.getRequestURI());
    }
}
