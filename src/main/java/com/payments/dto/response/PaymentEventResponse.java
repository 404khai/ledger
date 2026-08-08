package com.payments.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

@Schema(description = "Immutable payment ledger event")
public record PaymentEventResponse(
        @Schema(description = "Event identifier", example = "6f7c2b9c-7e6f-4f16-8c13-7a0e7c9f9f2e")
        UUID id,
        @Schema(description = "Entity category", example = "CHARGE")
        String entityType,
        @Schema(description = "Entity identifier", example = "6f7c2b9c-7e6f-4f16-8c13-7a0e7c9f9f2e")
        UUID entityId,
        @Schema(description = "Event name", example = "charge.succeeded")
        String eventType,
        @Schema(description = "Serialized event payload", example = "{\"status\":\"SUCCEEDED\"}")
        String payload,
        @Schema(description = "Event creation timestamp", example = "2026-08-08T12:00:00Z")
        Instant createdAt
) {
}
