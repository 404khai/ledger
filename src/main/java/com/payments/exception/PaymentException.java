package com.payments.exception;

import lombok.Getter;

@Getter
public class PaymentException extends RuntimeException {

    private final String code;
    private final int httpStatus;

    public PaymentException(String code, String message, int httpStatus) {
        super(message);
        this.code = code;
        this.httpStatus = httpStatus;
    }
}
