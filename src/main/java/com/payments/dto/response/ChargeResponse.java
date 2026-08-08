package com.payments.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

@Schema(description = "Charge returned by the payment engine")
public record ChargeResponse(
        @Schema(description = "Charge identifier", example = "6f7c2b9c-7e6f-4f16-8c13-7a0e7c9f9f2e")
        UUID id,
        @Schema(description = "Amount in the smallest currency unit", example = "100000")
        Long amountInKobo,
        @Schema(description = "Three-letter currency code", example = "NGN")
        String currency,
        @Schema(description = "Last four card digits", example = "0000")
        String cardLastFour,
        @Schema(description = "Merchant description", example = "Order 1234")
        String description,
        @Schema(description = "Charge state", example = "SUCCEEDED")
        String status,
        @Schema(description = "Failure code when the charge fails", example = "card_declined")
        String failureCode,
        @Schema(description = "Failure message when the charge fails", example = "The card was declined.")
        String failureMessage,
        @Schema(description = "Creation timestamp", example = "2026-08-08T12:00:00Z")
        Instant createdAt
) {
}
