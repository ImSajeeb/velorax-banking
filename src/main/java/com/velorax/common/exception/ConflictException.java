package com.velorax.common.exception;

import org.springframework.http.HttpStatus;

public class ConflictException extends VeloraXException {

    public ConflictException(String errorCode, String message) {
        super(HttpStatus.CONFLICT, errorCode, message);
    }
}
