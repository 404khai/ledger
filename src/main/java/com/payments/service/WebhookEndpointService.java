package com.payments.service;

import com.payments.domain.WebhookEndpoint;
import com.payments.dto.request.RegisterWebhookEndpointRequest;
import com.payments.dto.response.WebhookEndpointResponse;
import com.payments.exception.InvalidRequestException;
import com.payments.exception.ResourceNotFoundException;
import com.payments.repository.WebhookEndpointRepository;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WebhookEndpointService {

    private final WebhookEndpointRepository webhookEndpointRepository;

    public WebhookEndpointService(WebhookEndpointRepository webhookEndpointRepository) {
        this.webhookEndpointRepository = webhookEndpointRepository;
    }

    @Transactional
    public WebhookEndpointResponse register(RegisterWebhookEndpointRequest request) {
        if (request == null || request.url() == null || request.url().isBlank()
                || request.enabledEvents() == null || request.enabledEvents().isEmpty()) {
            throw new InvalidRequestException("Webhook URL and enabledEvents are required");
        }
        validateUrl(request.url());
        if (request.enabledEvents().stream().anyMatch(event -> event == null || event.isBlank())) {
            throw new InvalidRequestException("enabledEvents must not contain blank values");
        }

        WebhookEndpoint endpoint = WebhookEndpoint.create(
                request.url(), UUID.randomUUID().toString(), List.copyOf(request.enabledEvents()));
        return toResponse(webhookEndpointRepository.save(endpoint));
    }

    @Transactional
    public void deactivate(UUID id) {
        WebhookEndpoint endpoint = webhookEndpointRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Webhook endpoint not found: " + id));
        endpoint.deactivate();
        webhookEndpointRepository.save(endpoint);
    }

    private static void validateUrl(String url) {
        try {
            URI uri = new URI(url);
            if (!("http".equalsIgnoreCase(uri.getScheme())
                    || "https".equalsIgnoreCase(uri.getScheme()))
                    || uri.getHost() == null) {
                throw new InvalidRequestException("Webhook URL must be a valid HTTP or HTTPS URL");
            }
        } catch (URISyntaxException exception) {
            throw new InvalidRequestException("Webhook URL must be a valid HTTP or HTTPS URL");
        }
    }

    private static WebhookEndpointResponse toResponse(WebhookEndpoint endpoint) {
        return new WebhookEndpointResponse(
                endpoint.getId(), endpoint.getUrl(), endpoint.getEnabledEvents(),
                endpoint.getActive(), endpoint.getCreatedAt());
    }
}
