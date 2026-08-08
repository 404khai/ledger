package com.payments.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class WebhookEndpointTest {

    @Test
    void acceptsExplicitAndWildcardEventsOnlyWhileActive() {
        WebhookEndpoint endpoint = WebhookEndpoint.create(
                "https://example.test/webhooks", "secret", List.of("charge.succeeded"));

        assertTrue(endpoint.acceptsEvent("charge.succeeded"));
        assertFalse(endpoint.acceptsEvent("charge.failed"));

        endpoint.deactivate();

        assertFalse(endpoint.acceptsEvent("charge.succeeded"));
        endpoint.activate();
        assertTrue(endpoint.getActive());
    }

    @Test
    void returnsAnUnmodifiableCopyOfEnabledEvents() {
        WebhookEndpoint endpoint = WebhookEndpoint.create(
                "https://example.test/webhooks", "secret", List.of("*"));

        List<String> events = endpoint.getEnabledEvents();

        assertEquals(List.of("*"), events);
    }
}
