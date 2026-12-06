package com.velorax.common.exception;

import org.springframework.http.HttpStatus;

public class UnauthorizedAccessException extends VeloraXException {

    public UnauthorizedAccessException(String message) {
        super(HttpStatus.FORBIDDEN, "ACCESS_DENIED", message);
    }
}
