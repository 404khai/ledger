package com.payments.webhook;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class WebhookSignerTest {

    private final WebhookSigner webhookSigner = new WebhookSigner();

    @Test
    void signsPayloadWithSha256Hmac() {
        assertEquals(
                "sha256=88aab3ede8d3adf94d26ab90d3bafd4a2083070c3bcce9c014ee04a443847c0b",
                webhookSigner.sign("hello", "secret"));
    }
}
