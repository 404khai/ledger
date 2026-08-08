package com.payments.exception;

public class AuthenticationException extends PaymentException {

    public AuthenticationException(String message) {
        super("authentication_error", message, 401);
    }
}
