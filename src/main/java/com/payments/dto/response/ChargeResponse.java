package com.payments.dto.response;

import java.time.Instant;
import java.util.UUID;

public record ChargeResponse(
        UUID id,
        Long amountInKobo,
        String currency,
        String cardLastFour,
        String description,
        String status,
        String failureCode,
        String failureMessage,
        Instant createdAt
) {
}
