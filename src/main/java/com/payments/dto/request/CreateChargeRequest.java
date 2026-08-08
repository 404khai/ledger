package com.payments.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Request to create a simulated charge")
public record CreateChargeRequest(
        @Schema(description = "Amount in the smallest currency unit", example = "100000")
        @NotNull(message = "amountInKobo is required")
        @Min(value = 1, message = "amountInKobo must be at least 1")
        Long amountInKobo,
        @Schema(description = "Three-letter currency code", example = "NGN")
        @NotBlank(message = "currency is required")
        String currency,
        @Schema(description = "Card number used by the simulation", example = "4242424200000000")
        @NotBlank(message = "cardNumber is required")
        String cardNumber,
        @Schema(description = "Optional merchant description", example = "Order 1234")
        String description
) {
}
