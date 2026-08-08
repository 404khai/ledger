INSERT INTO webhook_endpoints (
    id,
    url,
    secret,
    enabled_events,
    active,
    created_at,
    updated_at
)
VALUES (
    '00000000-0000-0000-0000-000000000001',
    'https://webhook.site/test-placeholder',
    'phase1-test-secret',
    ARRAY['*'],
    TRUE,
    CURRENT_TIMESTAMP,
    CURRENT_TIMESTAMP
);
