package com.payments.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "Request to register a merchant webhook endpoint")
public record RegisterWebhookEndpointRequest(
        @Schema(description = "HTTP or HTTPS endpoint URL", example = "https://merchant.example/webhooks")
        @NotBlank(message = "url is required")
        String url,
        @Schema(description = "Event types accepted by the endpoint; use * for all supported events",
                example = "[\"charge.succeeded\", \"refund.succeeded\"]")
        @NotEmpty(message = "enabledEvents must contain at least one event")
        List<String> enabledEvents
) {
}
