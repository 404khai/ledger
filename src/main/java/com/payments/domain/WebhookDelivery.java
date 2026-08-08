package com.payments.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Getter
@Entity
@Table(name = "webhook_deliveries")
public class WebhookDelivery {

    public static final int MAX_ATTEMPTS = 8;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "webhook_endpoint_id", nullable = false)
    private UUID webhookEndpointId;

    @Column(name = "event_type", nullable = false, length = 50)
    private String eventType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private String payload;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private WebhookDeliveryStatus status;

    @Column(name = "attempt_count", nullable = false)
    private Integer attemptCount;

    @Column(name = "next_retry_at")
    private Instant nextRetryAt;

    @Column(name = "last_response_code")
    private Integer lastResponseCode;

    @Column(name = "last_response_body")
    private String lastResponseBody;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    protected WebhookDelivery() {
        // Required by JPA.
    }

    private WebhookDelivery(UUID webhookEndpointId, String eventType, String payload) {
        if (webhookEndpointId == null) {
            throw new IllegalArgumentException("webhookEndpointId must not be null");
        }
        if (eventType == null || eventType.isBlank()) {
            throw new IllegalArgumentException("eventType must not be blank");
        }
        if (payload == null) {
            throw new IllegalArgumentException("payload must not be null");
        }

        this.webhookEndpointId = webhookEndpointId;
        this.eventType = eventType;
        this.payload = payload;
        this.status = WebhookDeliveryStatus.PENDING;
        this.attemptCount = 0;
        this.createdAt = Instant.now();
    }

    public static WebhookDelivery create(UUID webhookEndpointId, String eventType, String payload) {
        return new WebhookDelivery(webhookEndpointId, eventType, payload);
    }

    public void markDelivered(int responseCode, String responseBody) {
        ensureDispatchable();
        attemptCount++;
        status = WebhookDeliveryStatus.DELIVERED;
        nextRetryAt = null;
        lastResponseCode = responseCode;
        lastResponseBody = responseBody;
    }

    public void markFailed(Integer responseCode, String responseBody, Instant nextRetryAt) {
        ensureDispatchable();
        attemptCount++;
        status = WebhookDeliveryStatus.FAILED;
        this.nextRetryAt = attemptCount < MAX_ATTEMPTS ? nextRetryAt : null;
        lastResponseCode = responseCode;
        lastResponseBody = responseBody;
    }

    public boolean isRetryable() {
        return status == WebhookDeliveryStatus.FAILED
                && attemptCount < MAX_ATTEMPTS
                && nextRetryAt != null;
    }

    private void ensureDispatchable() {
        if (status == WebhookDeliveryStatus.DELIVERED
                || attemptCount >= MAX_ATTEMPTS) {
            throw new IllegalStateException("This webhook delivery cannot be dispatched again");
        }
    }

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        if (createdAt == null) {
            createdAt = now;
        }
        if (updatedAt == null) {
            updatedAt = now;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }
}
