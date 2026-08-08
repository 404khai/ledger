package com.payments.exception;

public class ResourceNotFoundException extends PaymentException {

    public ResourceNotFoundException(String message) {
        super("resource_not_found", message, 404);
    }
}
