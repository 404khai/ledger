package com.payments.idempotency;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.payments.domain.IdempotencyKey;
import com.payments.domain.IdempotencyStatus;
import com.payments.exception.IdempotencyConflictException;
import com.payments.repository.IdempotencyKeyRepository;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class IdempotencyStoreTest {

    @Mock
    private IdempotencyKeyRepository repository;

    private IdempotencyStore store;

    @BeforeEach
    void setUp() {
        store = new IdempotencyStore(repository);
    }

    @Test
    void findActiveKeyReturnsOnlyUnexpiredKeys() {
        IdempotencyKey key = key(Instant.now().plusSeconds(60));
        when(repository.findByKey("key-1")).thenReturn(Optional.of(key));

        assertSame(key, store.findActiveKey("key-1").orElseThrow());
    }

    @Test
    void findActiveKeyIgnoresExpiredKeys() {
        when(repository.findByKey("key-1"))
                .thenReturn(Optional.of(key(Instant.now().minusSeconds(1))));

        assertEquals(Optional.empty(), store.findActiveKey("key-1"));
    }

    @Test
    void startRequestRejectsInFlightKeyUnderLock() {
        IdempotencyKey key = key(Instant.now().plusSeconds(60));
        when(repository.findByKeyForUpdate("key-1")).thenReturn(Optional.of(key));

        assertThrows(IdempotencyConflictException.class,
                () -> store.startRequest("key-1", "/v1/charges", "hash"));
        verify(repository, never()).insertIfAbsent(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void startRequestReturnsCompletedKeyWithoutInserting() {
        IdempotencyKey key = key(Instant.now().plusSeconds(60));
        key.complete(200, "{}");
        when(repository.findByKeyForUpdate("key-1")).thenReturn(Optional.of(key));

        assertSame(key, store.startRequest("key-1", "/v1/charges", "hash"));
        verify(repository, never()).insertIfAbsent(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void startRequestInsertsAndLocksNewKey() {
        IdempotencyKey key = key(Instant.now().plusSeconds(60));
        when(repository.findByKeyForUpdate("key-1"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(key));
        when(repository.insertIfAbsent(any(), eq("key-1"), eq("/v1/charges"), eq("hash"),
                eq(IdempotencyStatus.IN_FLIGHT.name()), any(), any())).thenReturn(1);

        assertSame(key, store.startRequest("key-1", "/v1/charges", "hash"));
        verify(repository).insertIfAbsent(any(), eq("key-1"), eq("/v1/charges"), eq("hash"),
                eq(IdempotencyStatus.IN_FLIGHT.name()), any(), any());
    }

    @Test
    void startRequestRejectsWhenAnotherTransactionClaimsTheKey() {
        IdempotencyKey key = key(Instant.now().plusSeconds(60));
        when(repository.findByKeyForUpdate("key-1"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(key));
        when(repository.insertIfAbsent(any(), eq("key-1"), eq("/v1/charges"), eq("hash"),
                eq(IdempotencyStatus.IN_FLIGHT.name()), any(), any())).thenReturn(0);

        assertThrows(IdempotencyConflictException.class,
                () -> store.startRequest("key-1", "/v1/charges", "hash"));
    }

    @Test
    void completeRequestPersistsResponse() {
        IdempotencyKey key = key(Instant.now().plusSeconds(60));
        when(repository.findByKeyForUpdate("key-1")).thenReturn(Optional.of(key));

        store.completeRequest("key-1", 200, "{\"ok\":true}");

        assertEquals(IdempotencyStatus.COMPLETED, key.getStatus());
        assertEquals("{\"ok\":true}", key.getResponseBody());
        verify(repository).save(key);
    }

    @Test
    void cleanupRemovesExpiredKeys() {
        store.cleanupExpiredKeys();

        verify(repository).deleteByExpiresAtBefore(any(Instant.class));
    }

    private static IdempotencyKey key(Instant expiresAt) {
        return IdempotencyKey.create("key-1", "/v1/charges", "hash", expiresAt);
    }
}
