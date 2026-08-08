package com.payments.webhook;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.payments.domain.PaymentEvent;
import com.payments.domain.WebhookDelivery;
import com.payments.domain.WebhookDeliveryStatus;
import com.payments.domain.WebhookEndpoint;
import com.payments.repository.PaymentEventRepository;
import com.payments.repository.WebhookDeliveryRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Service
public class WebhookDispatcher {

    private static final Logger log = LoggerFactory.getLogger(WebhookDispatcher.class);
    private static final List<Duration> RETRY_DELAYS = List.of(
            Duration.ofSeconds(10),
            Duration.ofSeconds(30),
            Duration.ofMinutes(2),
            Duration.ofMinutes(10),
            Duration.ofMinutes(30),
            Duration.ofHours(2),
            Duration.ofHours(8),
            Duration.ofHours(24));

    private final RestClient restClient;
    private final WebhookDeliveryRepository webhookDeliveryRepository;
    private final PaymentEventRepository paymentEventRepository;
    private final WebhookSigner webhookSigner;
    private final ObjectMapper objectMapper;

    public WebhookDispatcher(RestClient restClient,
                             WebhookDeliveryRepository webhookDeliveryRepository,
                             PaymentEventRepository paymentEventRepository,
                             WebhookSigner webhookSigner,
                             ObjectMapper objectMapper) {
        this.restClient = restClient;
        this.webhookDeliveryRepository = webhookDeliveryRepository;
        this.paymentEventRepository = paymentEventRepository;
        this.webhookSigner = webhookSigner;
        this.objectMapper = objectMapper;
    }

    @Async("webhookExecutor")
    @Transactional
    public void dispatch(WebhookDelivery delivery, WebhookEndpoint endpoint) {
        if (!isDispatchable(delivery)) {
            log.info("Skipping non-retryable webhook delivery {}", delivery.getId());
            return;
        }

        String signature = webhookSigner.sign(delivery.getPayload(), endpoint.getSecret());
        try {
            ResponseEntity<String> response = restClient.post()
                    .uri(endpoint.getUrl())
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-Payments-Signature", signature)
                    .header("X-Payments-Event", delivery.getEventType())
                    .body(delivery.getPayload())
                    .retrieve()
                    .toEntity(String.class);

            if (response.getStatusCode().is2xxSuccessful()) {
                delivery.markDelivered(response.getStatusCode().value(), response.getBody());
                webhookDeliveryRepository.save(delivery);
                appendDeliveryEvent(delivery, "webhook.delivered", response.getStatusCode().value());
                return;
            }

            markFailed(delivery, response.getStatusCode().value(), response.getBody());
        } catch (RestClientResponseException exception) {
            markFailed(delivery, exception.getStatusCode().value(), exception.getResponseBodyAsString());
        } catch (RestClientException exception) {
            markFailed(delivery, null, exception.getMessage());
        }
    }

    static Duration retryDelayForAttempt(int attemptNumber) {
        int index = Math.max(0, Math.min(attemptNumber - 1, RETRY_DELAYS.size() - 1));
        return RETRY_DELAYS.get(index);
    }

    private void markFailed(WebhookDelivery delivery, Integer responseCode, String responseBody) {
        int nextAttempt = delivery.getAttemptCount() + 1;
        Instant nextRetryAt = Instant.now().plus(retryDelayForAttempt(nextAttempt));
        delivery.markFailed(responseCode, responseBody, nextRetryAt);
        webhookDeliveryRepository.save(delivery);
        appendDeliveryEvent(delivery, "webhook.failed", responseCode);
        log.warn("Webhook delivery {} failed on attempt {} with response {}",
                delivery.getId(), delivery.getAttemptCount(), responseCode);
    }

    private void appendDeliveryEvent(WebhookDelivery delivery, String eventType, Integer responseCode) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("deliveryId", delivery.getId());
            payload.put("webhookEndpointId", delivery.getWebhookEndpointId());
            payload.put("eventType", delivery.getEventType());
            payload.put("status", delivery.getStatus().name());
            payload.put("attemptCount", delivery.getAttemptCount());
            payload.put("responseCode", responseCode);
            paymentEventRepository.save(PaymentEvent.of(
                    "WEBHOOK", delivery.getId(), eventType, objectMapper.writeValueAsString(payload)));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Failed to serialize webhook delivery event", exception);
        }
    }

    private static boolean isDispatchable(WebhookDelivery delivery) {
        return delivery.getStatus() == WebhookDeliveryStatus.PENDING
                || delivery.isRetryable();
    }
}
