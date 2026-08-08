package com.payments.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

public record RegisterWebhookEndpointRequest(
        @NotBlank(message = "url is required")
        String url,
        @NotEmpty(message = "enabledEvents must contain at least one event")
        List<String> enabledEvents
) {
}
