package com.payments.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Getter
@Entity
@Table(name = "webhook_endpoints")
public class WebhookEndpoint {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 1000)
    private String url;

    @Column(nullable = false, length = 255)
    private String secret;

    @Getter(AccessLevel.NONE)
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "enabled_events", nullable = false, columnDefinition = "text[]")
    private String[] enabledEvents;

    @Column(nullable = false)
    private Boolean active;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    protected WebhookEndpoint() {
        // Required by JPA.
    }

    private WebhookEndpoint(String url, String secret, List<String> enabledEvents) {
        if (url == null || url.isBlank()) {
            throw new IllegalArgumentException("url must not be blank");
        }
        if (secret == null || secret.isBlank()) {
            throw new IllegalArgumentException("secret must not be blank");
        }
        if (enabledEvents == null || enabledEvents.isEmpty()
                || enabledEvents.stream().anyMatch(event -> event == null || event.isBlank())) {
            throw new IllegalArgumentException("enabledEvents must contain at least one event");
        }

        this.url = url;
        this.secret = secret;
        this.enabledEvents = enabledEvents.toArray(String[]::new);
        this.active = true;
    }

    public static WebhookEndpoint create(String url, String secret, List<String> enabledEvents) {
        return new WebhookEndpoint(url, secret, enabledEvents);
    }

    public List<String> getEnabledEvents() {
        return Collections.unmodifiableList(Arrays.asList(enabledEvents.clone()));
    }

    public boolean acceptsEvent(String eventType) {
        Objects.requireNonNull(eventType, "eventType must not be null");
        return active && (getEnabledEvents().contains("*") || getEnabledEvents().contains(eventType));
    }

    public void deactivate() {
        active = false;
    }

    public void activate() {
        active = true;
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
