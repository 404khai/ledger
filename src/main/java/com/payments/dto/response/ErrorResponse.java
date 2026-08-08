package com.payments.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Standard error envelope returned by the API")
public record ErrorResponse(Error error) {

    @Schema(description = "Structured payment API error")
    public record Error(String code, String message, String param) {
    }
}
