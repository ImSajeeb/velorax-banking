package com.velorax.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Thrown when a banking business rule is violated (e.g., insufficient funds, frozen account).
 */
public class BusinessException extends VeloraXException {

    public BusinessException(String errorCode, String message) {
        super(HttpStatus.UNPROCESSABLE_ENTITY, errorCode, message);
    }
}
