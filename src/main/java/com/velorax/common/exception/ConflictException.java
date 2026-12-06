package com.velorax.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Thrown on uniqueness conflicts or mismatched idempotency key reuse.
 */
public class ConflictException extends VeloraXException {

    public ConflictException(String errorCode, String message) {
        super(HttpStatus.CONFLICT, errorCode, message);
    }
}
