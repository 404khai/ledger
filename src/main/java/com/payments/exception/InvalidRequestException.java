package com.payments.exception;

public class InvalidRequestException extends PaymentException {

    public InvalidRequestException(String message) {
        super("invalid_request", message, 400);
    }

    public InvalidRequestException(String code, String message) {
        super(code, message, 400);
    }
}
