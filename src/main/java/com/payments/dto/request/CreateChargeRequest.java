package com.payments.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record CreateChargeRequest(
        @NotNull(message = "amountInKobo is required")
        @Min(value = 1, message = "amountInKobo must be at least 1")
        Long amountInKobo,
        @NotBlank(message = "currency is required")
        String currency,
        @NotBlank(message = "cardNumber is required")
        String cardNumber,
        String description
) {
}
