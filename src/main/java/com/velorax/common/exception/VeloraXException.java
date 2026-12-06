package com.velorax.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Base domain exception carrying an HTTP status and machine-readable error code.
 */
public abstract class VeloraXException extends RuntimeException {

    private final HttpStatus status;
    private final String errorCode;

    protected VeloraXException(HttpStatus status, String errorCode, String message) {
        super(message);
        this.status = status;
        this.errorCode = errorCode;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getErrorCode() {
        return errorCode;
    }
}
