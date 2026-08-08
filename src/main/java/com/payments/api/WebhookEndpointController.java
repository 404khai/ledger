package com.payments.api;

import com.payments.dto.request.RegisterWebhookEndpointRequest;
import com.payments.dto.response.WebhookEndpointResponse;
import com.payments.service.WebhookEndpointService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/webhook-endpoints")
public class WebhookEndpointController {

    private final WebhookEndpointService webhookEndpointService;

    public WebhookEndpointController(WebhookEndpointService webhookEndpointService) {
        this.webhookEndpointService = webhookEndpointService;
    }

    @Operation(summary = "Register a webhook endpoint")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Webhook endpoint registered"),
            @ApiResponse(responseCode = "400", description = "Invalid endpoint request"),
            @ApiResponse(responseCode = "401", description = "Authentication failed")
    })
    @PostMapping
    public ResponseEntity<WebhookEndpointResponse> register(
            @Valid @RequestBody RegisterWebhookEndpointRequest request) {
        return ResponseEntity.ok(webhookEndpointService.register(request));
    }

    @Operation(summary = "Deactivate a webhook endpoint")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Webhook endpoint deactivated"),
            @ApiResponse(responseCode = "401", description = "Authentication failed"),
            @ApiResponse(responseCode = "404", description = "Webhook endpoint not found")
    })
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deactivate(@PathVariable UUID id) {
        webhookEndpointService.deactivate(id);
        return ResponseEntity.noContent().build();
    }
}
