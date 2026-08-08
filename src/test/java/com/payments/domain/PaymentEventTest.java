package com.payments.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class PaymentEventTest {

    @Test
    void factoryCreatesImmutableLedgerRecord() {
        UUID entityId = UUID.randomUUID();

        PaymentEvent event = PaymentEvent.of("CHARGE", entityId, "charge.created", "{\"amount\":100}");

        assertEquals("CHARGE", event.getEntityType());
        assertEquals(entityId, event.getEntityId());
        assertEquals("charge.created", event.getEventType());
        assertEquals("{\"amount\":100}", event.getPayload());
    }
}
