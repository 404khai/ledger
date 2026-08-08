package com.payments.dto.response;

import java.time.Instant;
import java.util.UUID;

public record PaymentEventResponse(
        UUID id,
        String entityType,
        UUID entityId,
        String eventType,
        String payload,
        Instant createdAt
) {
}
