package com.px100.api.exceptions;

import org.springframework.http.HttpStatus;

public class PurchaseException extends RuntimeException{
    private final HttpStatus status;
    private final String code;

    public PurchaseException(
            HttpStatus status,
            String code,
            String message
    ) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }
}
