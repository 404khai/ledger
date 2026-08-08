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
import java.util.Objects;
import java.util.UUID;
import lombok.Getter;

@Getter
@Entity
@Table(name = "refunds")
public class Refund {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "charge_id", nullable = false)
    private UUID chargeId;

    @Column(name = "amount_in_kobo", nullable = false)
    private Long amountInKobo;

    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RefundStatus status;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    protected Refund() {
        // Required by JPA.
    }

    private Refund(UUID id, UUID chargeId, Long amountInKobo, String reason) {
        if (chargeId == null) {
            throw new IllegalArgumentException("chargeId must not be null");
        }
        if (amountInKobo == null || amountInKobo <= 0) {
            throw new IllegalArgumentException("amountInKobo must be greater than zero");
        }

        this.id = id;
        this.chargeId = chargeId;
        this.amountInKobo = amountInKobo;
        this.reason = reason;
        this.status = RefundStatus.PENDING;
    }

    public static Refund create(UUID chargeId, Long amountInKobo, String reason) {
        return new Refund(null, chargeId, amountInKobo, reason);
    }

    public static Refund create(UUID id, UUID chargeId, Long amountInKobo, String reason) {
        return new Refund(Objects.requireNonNull(id, "id must not be null"), chargeId,
                amountInKobo, reason);
    }

    public void markSucceeded() {
        ensurePending();
        this.status = RefundStatus.SUCCEEDED;
    }

    public void markFailed() {
        ensurePending();
        this.status = RefundStatus.FAILED;
    }

    private void ensurePending() {
        if (status != RefundStatus.PENDING) {
            throw new IllegalStateException("A terminal refund cannot transition again");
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
