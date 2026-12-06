package com.velorax.common.exception;

import org.springframework.http.HttpStatus;

public class BusinessException extends VeloraXException {

    public BusinessException(String errorCode, String message) {
        super(HttpStatus.UNPROCESSABLE_ENTITY, errorCode, message);
    }
}
