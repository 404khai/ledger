package com.payments.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

@Schema(description = "Request to refund all or part of a succeeded charge")
public record CreateRefundRequest(
        @Schema(description = "Charge to reverse", example = "6f7c2b9c-7e6f-4f16-8c13-7a0e7c9f9f2e")
        @NotNull(message = "chargeId is required")
        UUID chargeId,
        @Schema(description = "Refund amount in the smallest currency unit", example = "50000")
        @NotNull(message = "amountInKobo is required")
        @Min(value = 1, message = "amountInKobo must be at least 1")
        Long amountInKobo,
        @Schema(description = "Optional reason for the refund", example = "Customer request")
        String reason
) {
}
