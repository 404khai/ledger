package com.payments.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class RefundTest {

    @Test
    void createStartsPending() {
        UUID chargeId = UUID.randomUUID();
        Refund refund = Refund.create(chargeId, 500L, "Customer request");

        assertEquals(chargeId, refund.getChargeId());
        assertEquals(500L, refund.getAmountInKobo());
        assertEquals(RefundStatus.PENDING, refund.getStatus());
    }

    @Test
    void markSucceededPreventsAnotherTransition() {
        Refund refund = Refund.create(UUID.randomUUID(), 500L, null);

        refund.markSucceeded();

        assertEquals(RefundStatus.SUCCEEDED, refund.getStatus());
        assertThrows(IllegalStateException.class, refund::markFailed);
    }

    @Test
    void markFailedPreventsAnotherTransition() {
        Refund refund = Refund.create(UUID.randomUUID(), 500L, null);

        refund.markFailed();

        assertEquals(RefundStatus.FAILED, refund.getStatus());
        assertThrows(IllegalStateException.class, refund::markSucceeded);
    }
}
