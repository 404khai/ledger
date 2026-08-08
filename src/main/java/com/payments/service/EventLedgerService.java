package com.payments.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.payments.domain.PaymentEvent;
import com.payments.domain.WebhookDelivery;
import com.payments.domain.WebhookEndpoint;
import com.payments.dto.response.PaymentEventResponse;
import com.payments.repository.PaymentEventRepository;
import com.payments.repository.WebhookDeliveryRepository;
import com.payments.repository.WebhookEndpointRepository;
import com.payments.webhook.WebhookDispatcher;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EventLedgerService {

    private final PaymentEventRepository paymentEventRepository;
    private final ObjectMapper objectMapper;
    private final WebhookEndpointRepository webhookEndpointRepository;
    private final WebhookDeliveryRepository webhookDeliveryRepository;
    private final WebhookDispatcher webhookDispatcher;

    public EventLedgerService(PaymentEventRepository paymentEventRepository, ObjectMapper objectMapper,
                              WebhookEndpointRepository webhookEndpointRepository,
                              WebhookDeliveryRepository webhookDeliveryRepository,
                              WebhookDispatcher webhookDispatcher) {
        this.paymentEventRepository = paymentEventRepository;
        this.objectMapper = objectMapper;
        this.webhookEndpointRepository = webhookEndpointRepository;
        this.webhookDeliveryRepository = webhookDeliveryRepository;
        this.webhookDispatcher = webhookDispatcher;
    }

    @Transactional
    public void appendEvent(String entityType, UUID entityId, String eventType, Object payload) {
        String payloadJson;
        try {
            payloadJson = objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Failed to serialize payment event payload", exception);
        }

        paymentEventRepository.save(PaymentEvent.of(entityType, entityId, eventType, payloadJson));
        if (isWebhookEvent(eventType)) {
            createAndDispatchDeliveries(eventType, payloadJson);
        }
    }

    @Transactional(readOnly = true)
    public List<PaymentEventResponse> getEventsForEntity(UUID entityId, String entityType) {
        return paymentEventRepository.findByEntityIdAndEntityTypeOrderByCreatedAtAsc(entityId, entityType)
                .stream()
                .map(EventLedgerService::toResponse)
                .toList();
    }

    private static PaymentEventResponse toResponse(PaymentEvent event) {
        return new PaymentEventResponse(
                event.getId(),
                event.getEntityType(),
                event.getEntityId(),
                event.getEventType(),
                event.getPayload(),
                event.getCreatedAt());
    }

    private void createAndDispatchDeliveries(String eventType, String payload) {
        for (WebhookEndpoint endpoint : webhookEndpointRepository.findByActiveTrue()) {
            if (!endpoint.acceptsEvent(eventType)) {
                continue;
            }
            WebhookDelivery delivery = WebhookDelivery.create(endpoint.getId(), eventType, payload);
            WebhookDelivery savedDelivery = webhookDeliveryRepository.save(delivery);
            if (savedDelivery == null) {
                savedDelivery = delivery;
            }
            dispatchAfterCommit(savedDelivery, endpoint);
        }
    }

    private void dispatchAfterCommit(WebhookDelivery delivery, WebhookEndpoint endpoint) {
        Runnable dispatch = () -> webhookDispatcher.dispatch(delivery, endpoint);
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            dispatch.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                dispatch.run();
            }
        });
    }

    private static boolean isWebhookEvent(String eventType) {
        return eventType.equals("charge.succeeded")
                || eventType.equals("charge.failed")
                || eventType.equals("refund.succeeded")
                || eventType.equals("refund.failed");
    }
}
