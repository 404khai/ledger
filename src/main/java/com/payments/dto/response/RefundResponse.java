package com.payments.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

@Schema(description = "Refund returned by the payment engine")
public record RefundResponse(
        @Schema(description = "Refund identifier", example = "6f7c2b9c-7e6f-4f16-8c13-7a0e7c9f9f2e")
        UUID id,
        @Schema(description = "Original charge identifier", example = "6f7c2b9c-7e6f-4f16-8c13-7a0e7c9f9f2e")
        UUID chargeId,
        @Schema(description = "Refund amount in the smallest currency unit", example = "50000")
        Long amountInKobo,
        @Schema(description = "Refund reason", example = "Customer request")
        String reason,
        @Schema(description = "Refund state", example = "SUCCEEDED")
        String status,
        @Schema(description = "Creation timestamp", example = "2026-08-08T12:00:00Z")
        Instant createdAt
) {
}
