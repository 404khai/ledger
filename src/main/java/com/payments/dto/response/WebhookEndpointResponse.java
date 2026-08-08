package com.payments.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Schema(description = "Registered webhook endpoint")
public record WebhookEndpointResponse(
        @Schema(description = "Webhook endpoint identifier", example = "6f7c2b9c-7e6f-4f16-8c13-7a0e7c9f9f2e")
        UUID id,
        @Schema(description = "Registered endpoint URL", example = "https://merchant.example/webhooks")
        String url,
        @Schema(description = "Events delivered to this endpoint", example = "[\"charge.succeeded\"]")
        List<String> enabledEvents,
        @Schema(description = "Whether the endpoint receives new deliveries", example = "true")
        Boolean active,
        @Schema(description = "Registration timestamp", example = "2026-08-08T12:00:00Z")
        Instant createdAt
) {
}
