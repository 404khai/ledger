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
import lombok.AccessLevel;
import lombok.Getter;

@Getter
@Entity
@Table(name = "charges")
public class Charge {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "idempotency_key")
    private String idempotencyKey;

    @Column(name = "amount_in_kobo", nullable = false)
    private Long amountInKobo;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "card_last_four", length = 4)
    private String cardLastFour;

    @Column(name = "card_number_full", length = 20)
    private String cardNumberFull;

    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ChargeStatus status;

    @Column(name = "failure_code", length = 50)
    private String failureCode;

    @Column(name = "failure_message")
    private String failureMessage;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    protected Charge() {
        // Required by JPA.
    }

    private Charge(UUID id, Long amountInKobo, String currency, String cardNumberFull,
                   String description, String idempotencyKey) {
        if (amountInKobo == null || amountInKobo <= 0) {
            throw new IllegalArgumentException("amountInKobo must be greater than zero");
        }
        if (currency == null || currency.isBlank() || currency.length() > 3) {
            throw new IllegalArgumentException("currency must be a non-empty three-character value");
        }
        if (cardNumberFull == null || cardNumberFull.isBlank()) {
            throw new IllegalArgumentException("cardNumberFull must not be blank");
        }

        this.id = id;
        this.amountInKobo = amountInKobo;
        this.currency = currency;
        this.cardNumberFull = cardNumberFull;
        this.cardLastFour = cardNumberFull.length() <= 4
                ? cardNumberFull
                : cardNumberFull.substring(cardNumberFull.length() - 4);
        this.description = description;
        this.idempotencyKey = idempotencyKey;
        this.status = ChargeStatus.PENDING;
    }

    public static Charge create(Long amountInKobo, String currency, String cardNumberFull,
                                String description, String idempotencyKey) {
        return new Charge(null, amountInKobo, currency, cardNumberFull, description, idempotencyKey);
    }

    public static Charge create(UUID id, Long amountInKobo, String currency, String cardNumberFull,
                                String description, String idempotencyKey) {
        return new Charge(Objects.requireNonNull(id, "id must not be null"), amountInKobo,
                currency, cardNumberFull, description, idempotencyKey);
    }

    public void markSucceeded() {
        ensurePending();
        this.status = ChargeStatus.SUCCEEDED;
        this.failureCode = null;
        this.failureMessage = null;
    }

    public void markFailed(String failureCode, String failureMessage) {
        ensurePending();
        if (failureCode == null || failureCode.isBlank()) {
            throw new IllegalArgumentException("failureCode must not be blank");
        }
        this.status = ChargeStatus.FAILED;
        this.failureCode = failureCode;
        this.failureMessage = failureMessage;
    }

    private void ensurePending() {
        if (status != ChargeStatus.PENDING) {
            throw new IllegalStateException("A terminal charge cannot transition again");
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
