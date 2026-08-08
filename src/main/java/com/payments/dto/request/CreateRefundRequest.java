package com.payments.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record CreateRefundRequest(
        @NotNull(message = "chargeId is required")
        UUID chargeId,
        @NotNull(message = "amountInKobo is required")
        @Min(value = 1, message = "amountInKobo must be at least 1")
        Long amountInKobo,
        String reason
) {
}
