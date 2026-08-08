package com.payments.dto.response;

public record ErrorResponse(Error error) {

    public record Error(String code, String message, String param) {
    }
}
