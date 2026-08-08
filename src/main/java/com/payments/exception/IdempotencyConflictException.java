package com.payments.exception;

public class IdempotencyConflictException extends PaymentException {

    public IdempotencyConflictException(String message) {
        super("idempotency_conflict", message, 409);
    }
}
