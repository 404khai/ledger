package com.payments.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class ChargeTest {

    @Test
    void createStartsPendingAndDerivesCardLastFour() {
        Charge charge = Charge.create(1_500L, "NGN", "4242424242420000", "Test charge", "key-1");

        assertEquals(ChargeStatus.PENDING, charge.getStatus());
        assertEquals("0000", charge.getCardLastFour());
        assertEquals(1_500L, charge.getAmountInKobo());
        assertEquals("key-1", charge.getIdempotencyKey());
        assertNull(charge.getFailureCode());
    }

    @Test
    void markSucceededTransitionsPendingChargeToTerminalState() {
        Charge charge = Charge.create(1L, "NGN", "0000", null, null);

        charge.markSucceeded();

        assertEquals(ChargeStatus.SUCCEEDED, charge.getStatus());
        assertTrueTerminal(charge.getStatus());
        assertThrows(IllegalStateException.class, () -> charge.markFailed("declined", "Declined"));
    }

    @Test
    void markFailedStoresFailureDetailsAndPreventsFurtherTransitions() {
        Charge charge = Charge.create(1L, "NGN", "1111", null, null);

        charge.markFailed("card_declined", "The card was declined.");

        assertEquals(ChargeStatus.FAILED, charge.getStatus());
        assertEquals("card_declined", charge.getFailureCode());
        assertEquals("The card was declined.", charge.getFailureMessage());
        assertThrows(IllegalStateException.class, charge::markSucceeded);
    }

    private static void assertTrueTerminal(ChargeStatus status) {
        if (!status.isTerminal()) {
            throw new AssertionError("Expected a terminal status");
        }
    }
}
