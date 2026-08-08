package com.payments.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WebhookDeliveryTest {

    @Test
    void createStartsPendingWithNoAttempts() {
        WebhookDelivery delivery = WebhookDelivery.create(
                UUID.randomUUID(), "charge.succeeded", "{\"id\":\"charge-id\"}");

        assertEquals(WebhookDeliveryStatus.PENDING, delivery.getStatus());
        assertEquals(0, delivery.getAttemptCount());
        assertFalse(delivery.isRetryable());
    }

    @Test
    void successfulDeliveryBecomesTerminal() {
        WebhookDelivery delivery = WebhookDelivery.create(
                UUID.randomUUID(), "charge.succeeded", "{}");

        delivery.markDelivered(200, "ok");

        assertEquals(WebhookDeliveryStatus.DELIVERED, delivery.getStatus());
        assertEquals(1, delivery.getAttemptCount());
        assertEquals(200, delivery.getLastResponseCode());
        assertNull(delivery.getNextRetryAt());
        assertThrows(IllegalStateException.class, () -> delivery.markDelivered(200, "ok"));
    }

    @Test
    void failedDeliverySchedulesRetryUntilMaximumAttempts() {
        WebhookDelivery delivery = WebhookDelivery.create(
                UUID.randomUUID(), "charge.succeeded", "{}");
        Instant retryAt = Instant.now().plusSeconds(10);

        delivery.markFailed(500, "failed", retryAt);

        assertEquals(WebhookDeliveryStatus.FAILED, delivery.getStatus());
        assertEquals(1, delivery.getAttemptCount());
        assertEquals(retryAt, delivery.getNextRetryAt());
        assertTrue(delivery.isRetryable());

        for (int attempt = 1; attempt < WebhookDelivery.MAX_ATTEMPTS; attempt++) {
            delivery.markFailed(500, "failed", retryAt);
        }

        assertEquals(WebhookDelivery.MAX_ATTEMPTS, delivery.getAttemptCount());
        assertNull(delivery.getNextRetryAt());
        assertFalse(delivery.isRetryable());
        assertThrows(IllegalStateException.class, () -> delivery.markFailed(500, "failed", retryAt));
    }
}
