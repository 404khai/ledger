package com.payments.dto.response;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record WebhookEndpointResponse(
        UUID id,
        String url,
        List<String> enabledEvents,
        Boolean active,
        Instant createdAt
) {
}
