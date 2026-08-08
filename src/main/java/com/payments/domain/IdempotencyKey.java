package com.payments.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;

@Getter
@Entity
@Table(name = "idempotency_keys")
public class IdempotencyKey {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "key", nullable = false, unique = true, length = 255)
    private String key;

    @Column(name = "request_path", length = 500)
    private String requestPath;

    @Column(name = "request_body_hash", length = 64)
    private String requestBodyHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private IdempotencyStatus status;

    @Column(name = "response_status")
    private Integer responseStatus;

    @Column(name = "response_body")
    private String responseBody;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected IdempotencyKey() {
        // Required by JPA.
    }

    private IdempotencyKey(String key, String requestPath, String requestBodyHash,
                           Instant expiresAt) {
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("key must not be blank");
        }
        if (expiresAt == null) {
            throw new IllegalArgumentException("expiresAt must not be null");
        }

        this.key = key;
        this.requestPath = requestPath;
        this.requestBodyHash = requestBodyHash;
        this.status = IdempotencyStatus.IN_FLIGHT;
        this.expiresAt = expiresAt;
        this.createdAt = Instant.now();
    }

    public static IdempotencyKey create(String key, String requestPath, String requestBodyHash,
                                        Instant expiresAt) {
        return new IdempotencyKey(key, requestPath, requestBodyHash, expiresAt);
    }

    public boolean isExpired(Instant now) {
        return !expiresAt.isAfter(now);
    }

    public void complete(int responseStatus, String responseBody) {
        if (status == IdempotencyStatus.COMPLETED) {
            throw new IllegalStateException("An idempotency key can only be completed once");
        }
        this.status = IdempotencyStatus.COMPLETED;
        this.responseStatus = responseStatus;
        this.responseBody = responseBody;
    }
}
