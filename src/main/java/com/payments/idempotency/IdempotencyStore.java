package com.payments.idempotency;

import com.payments.domain.IdempotencyKey;
import com.payments.domain.IdempotencyStatus;
import com.payments.exception.IdempotencyConflictException;
import com.payments.repository.IdempotencyKeyRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IdempotencyStore {

    private static final long KEY_TTL_HOURS = 24;

    private final IdempotencyKeyRepository repository;

    public IdempotencyStore(IdempotencyKeyRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public Optional<IdempotencyKey> findActiveKey(String key) {
        return repository.findByKey(key)
                .filter(existing -> !existing.isExpired(Instant.now()));
    }

    @Transactional
    public IdempotencyKey startRequest(String key, String requestPath, String requestBodyHash) {
        Instant now = Instant.now();
        Optional<IdempotencyKey> locked = repository.findByKeyForUpdate(key);
        if (locked.isPresent()) {
            IdempotencyKey existing = locked.get();
            if (existing.isExpired(now)) {
                repository.delete(existing);
                repository.flush();
            } else {
                return resolveExisting(existing);
            }
        }

        Instant expiresAt = now.plus(KEY_TTL_HOURS, ChronoUnit.HOURS);
        int inserted = repository.insertIfAbsent(
                UUID.randomUUID(), key, requestPath, requestBodyHash,
                IdempotencyStatus.IN_FLIGHT.name(), expiresAt, now);

        IdempotencyKey claimed = repository.findByKeyForUpdate(key)
                .orElseThrow(() -> new IdempotencyConflictException(
                        "The idempotency key is currently being processed."));
        return inserted == 1 ? claimed : resolveExisting(claimed);
    }

    @Transactional
    public void completeRequest(String key, int responseStatus, String responseBody) {
        IdempotencyKey idempotencyKey = repository.findByKeyForUpdate(key)
                .orElseThrow(() -> new IllegalStateException(
                        "Cannot complete an unknown idempotency key: " + key));
        idempotencyKey.complete(responseStatus, responseBody);
        repository.save(idempotencyKey);
    }

    @Scheduled(fixedDelay = 3_600_000)
    @Transactional
    public void cleanupExpiredKeys() {
        repository.deleteByExpiresAtBefore(Instant.now());
    }

    private static IdempotencyKey resolveExisting(IdempotencyKey existing) {
        if (existing.getStatus() == IdempotencyStatus.IN_FLIGHT) {
            throw new IdempotencyConflictException(
                    "The idempotency key is currently being processed.");
        }
        return existing;
    }
}
