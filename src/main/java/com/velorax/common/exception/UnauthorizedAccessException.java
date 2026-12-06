package com.velorax.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Thrown when an authenticated user attempts to access or mutate another customer's resource.
 */
public class UnauthorizedAccessException extends VeloraXException {

    public UnauthorizedAccessException(String message) {
        super(HttpStatus.FORBIDDEN, "ACCESS_DENIED", message);
    }
}
