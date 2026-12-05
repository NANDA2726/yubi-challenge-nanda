package com.nanda.bond.api;

import com.nanda.bond.api.ApiModels.ErrorBody;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Maps the three failure kinds we expect to clean JSON errors. There is deliberately no catch-all handler:
 * one would turn Spring's own 404/405/415 responses into 500s.
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorBody invalidRequest(IllegalArgumentException e) {
        return new ErrorBody("invalid_request", e.getMessage());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorBody malformedRequest(HttpMessageNotReadableException e) {
        return new ErrorBody("malformed_request",
                "Request body is missing or is not valid JSON. Dates must be yyyy-MM-dd and enum values must match exactly.");
    }

    @ExceptionHandler(IllegalStateException.class)
    @ResponseStatus(HttpStatus.UNPROCESSABLE_ENTITY)
    public ErrorBody calculationFailed(IllegalStateException e) {
        return new ErrorBody("calculation_failed", e.getMessage());
    }
}