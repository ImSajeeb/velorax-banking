package com.velorax.common.exception;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.Map;

/**
 * Standard error payload returned by {@link GlobalExceptionHandler}.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiErrorResponse(
        boolean success,
        String errorCode,
        String message,
        String path,
        Map<String, String> validationErrors,
        Instant timestamp
) {
    public static ApiErrorResponse of(String errorCode, String message, String path) {
        return new ApiErrorResponse(false, errorCode, message, path, null, Instant.now());
    }

    public static ApiErrorResponse validation(String message, String path, Map<String, String> errors) {
        return new ApiErrorResponse(false, "VALIDATION_ERROR", message, path, errors, Instant.now());
    }
}
