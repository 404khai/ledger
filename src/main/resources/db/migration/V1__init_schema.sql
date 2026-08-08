CREATE TABLE charges (
    id UUID PRIMARY KEY,
    idempotency_key VARCHAR(255),
    amount_in_kobo BIGINT NOT NULL CHECK (amount_in_kobo > 0),
    currency VARCHAR(3) NOT NULL DEFAULT 'NGN',
    card_last_four VARCHAR(4),
    card_number_full VARCHAR(20),
    description TEXT,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    failure_code VARCHAR(50),
    failure_message TEXT,
    created_at TIMESTAMPTZ,
    updated_at TIMESTAMPTZ
);

CREATE TABLE refunds (
    id UUID PRIMARY KEY,
    charge_id UUID NOT NULL REFERENCES charges(id),
    amount_in_kobo BIGINT NOT NULL CHECK (amount_in_kobo > 0),
    reason TEXT,
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ,
    updated_at TIMESTAMPTZ
);

CREATE TABLE payment_events (
    id UUID PRIMARY KEY,
    entity_type VARCHAR(20) NOT NULL,
    entity_id UUID NOT NULL,
    event_type VARCHAR(50) NOT NULL,
    payload JSONB,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE idempotency_keys (
    id UUID PRIMARY KEY,
    key VARCHAR(255) NOT NULL UNIQUE,
    request_path VARCHAR(500),
    request_body_hash VARCHAR(64),
    status VARCHAR(20) NOT NULL DEFAULT 'IN_FLIGHT',
    response_status INT,
    response_body TEXT,
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE webhook_endpoints (
    id UUID PRIMARY KEY,
    url VARCHAR(1000) NOT NULL,
    secret VARCHAR(255) NOT NULL,
    enabled_events TEXT[] NOT NULL,
    active BOOLEAN NOT NULL DEFAULT true,
    created_at TIMESTAMPTZ,
    updated_at TIMESTAMPTZ
);

CREATE TABLE webhook_deliveries (
    id UUID PRIMARY KEY,
    webhook_endpoint_id UUID NOT NULL REFERENCES webhook_endpoints(id),
    event_type VARCHAR(50) NOT NULL,
    payload JSONB NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    attempt_count INT NOT NULL DEFAULT 0,
    next_retry_at TIMESTAMPTZ,
    last_response_code INT,
    last_response_body TEXT,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ
);

CREATE INDEX idx_idempotency_keys_expires_at
    ON idempotency_keys (expires_at);

CREATE INDEX idx_webhook_deliveries_next_retry_at_failed
    ON webhook_deliveries (next_retry_at)
    WHERE status = 'FAILED';

CREATE INDEX idx_payment_events_entity
    ON payment_events (entity_id, entity_type);
