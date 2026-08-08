package com.payments.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.payments.domain.PaymentEvent;
import com.payments.dto.response.PaymentEventResponse;
import com.payments.repository.PaymentEventRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EventLedgerService {

    private final PaymentEventRepository paymentEventRepository;
    private final ObjectMapper objectMapper;

    public EventLedgerService(PaymentEventRepository paymentEventRepository, ObjectMapper objectMapper) {
        this.paymentEventRepository = paymentEventRepository;
        this.objectMapper = objectMapper;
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
}
