package com.payments.dto.response;

import java.time.Instant;
import java.util.UUID;

public record RefundResponse(
        UUID id,
        UUID chargeId,
        Long amountInKobo,
        String reason,
        String status,
        Instant createdAt
) {
}
