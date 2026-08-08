package com.payments.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class IdempotencyKeyTest {

    @Test
    void createStartsInFlightAndTracksExpiration() {
        Instant expiresAt = Instant.now().plusSeconds(60);
        IdempotencyKey key = IdempotencyKey.create("key-1", "/v1/charges", "hash", expiresAt);

        assertEquals(IdempotencyStatus.IN_FLIGHT, key.getStatus());
        assertFalse(key.isExpired(Instant.now()));
        assertTrue(key.isExpired(expiresAt));
        assertTrue(key.isExpired(expiresAt.plusNanos(1)));
    }

    @Test
    void completeStoresResponseAndCanOnlyRunOnce() {
        IdempotencyKey key = IdempotencyKey.create(
                "key-1", "/v1/charges", "hash", Instant.now().plusSeconds(60));

        key.complete(200, "{\"id\":\"charge-id\"}");

        assertEquals(IdempotencyStatus.COMPLETED, key.getStatus());
        assertEquals(200, key.getResponseStatus());
        assertEquals("{\"id\":\"charge-id\"}", key.getResponseBody());
        assertThrows(IllegalStateException.class, () -> key.complete(200, "{}"));
    }
}
