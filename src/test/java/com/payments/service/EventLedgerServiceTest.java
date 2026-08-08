package com.payments.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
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
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class EventLedgerServiceTest {

    @Mock
    private PaymentEventRepository paymentEventRepository;

    @Mock
    private WebhookEndpointRepository webhookEndpointRepository;

    @Mock
    private WebhookDeliveryRepository webhookDeliveryRepository;

    @Mock
    private WebhookDispatcher webhookDispatcher;

    private EventLedgerService eventLedgerService;

    @BeforeEach
    void setUp() {
        eventLedgerService = new EventLedgerService(
                paymentEventRepository,
                new ObjectMapper(),
                webhookEndpointRepository,
                webhookDeliveryRepository,
                webhookDispatcher);
    }

    @Test
    void serializesAndSavesEventPayload() throws Exception {
        UUID entityId = UUID.randomUUID();
        eventLedgerService.appendEvent("CHARGE", entityId, "charge.created",
                Map.of("amountInKobo", 1_000L));

        ArgumentCaptor<PaymentEvent> captor = ArgumentCaptor.forClass(PaymentEvent.class);
        verify(paymentEventRepository).save(captor.capture());
        PaymentEvent saved = captor.getValue();
        JsonNode payload = new ObjectMapper().readTree(saved.getPayload());

        assertEquals("CHARGE", saved.getEntityType());
        assertEquals(entityId, saved.getEntityId());
        assertEquals("charge.created", saved.getEventType());
        assertEquals(1_000L, payload.get("amountInKobo").asLong());
    }

    @Test
    void mapsEventsToResponseDtosInRepositoryOrder() {
        UUID entityId = UUID.randomUUID();
        PaymentEvent first = PaymentEvent.of("CHARGE", entityId, "charge.created", "{}");
        PaymentEvent second = PaymentEvent.of("CHARGE", entityId, "charge.succeeded", "{}");
        when(paymentEventRepository.findByEntityIdAndEntityTypeOrderByCreatedAtAsc(entityId, "CHARGE"))
                .thenReturn(List.of(first, second));

        List<PaymentEventResponse> responses = eventLedgerService.getEventsForEntity(entityId, "CHARGE");

        assertEquals(2, responses.size());
        assertEquals("charge.created", responses.get(0).eventType());
        assertEquals("charge.succeeded", responses.get(1).eventType());
        assertTrue(responses.stream().allMatch(response -> response.entityId().equals(entityId)));
    }

    @Test
    void createsAndDispatchesDeliveryForTerminalWebhookEvent() {
        UUID entityId = UUID.randomUUID();
        WebhookEndpoint endpoint = mock(WebhookEndpoint.class);
        when(endpoint.getId()).thenReturn(UUID.randomUUID());
        when(endpoint.acceptsEvent("charge.succeeded")).thenReturn(true);
        when(webhookEndpointRepository.findByActiveTrue()).thenReturn(List.of(endpoint));
        when(webhookDeliveryRepository.save(any(WebhookDelivery.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        eventLedgerService.appendEvent("CHARGE", entityId, "charge.succeeded", Map.of("id", entityId));

        verify(webhookDeliveryRepository).save(any(WebhookDelivery.class));
        verify(webhookDispatcher).dispatch(any(WebhookDelivery.class),
                org.mockito.Mockito.same(endpoint));
    }
}
