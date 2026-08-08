package com.payments.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.payments.domain.Charge;
import com.payments.dto.request.CreateChargeRequest;
import com.payments.dto.response.ChargeResponse;
import com.payments.exception.ResourceNotFoundException;
import com.payments.repository.ChargeRepository;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ChargeServiceTest {

    @Mock
    private ChargeRepository chargeRepository;

    @Mock
    private EventLedgerService eventLedgerService;

    private ChargeService chargeService;

    @BeforeEach
    void setUp() {
        chargeService = new ChargeService(chargeRepository, eventLedgerService);
        lenient().when(chargeRepository.save(any(Charge.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void createsSuccessfulChargeForCardEndingIn0000() {
        ChargeResponse response = chargeService.createCharge(
                new CreateChargeRequest(1_000L, "NGN", "4242424200000000", "Test charge"),
                "idem-1");

        assertNotNull(response.id());
        assertEquals("SUCCEEDED", response.status());
        assertEquals("0000", response.cardLastFour());
        assertNull(response.failureCode());
        verifyTwoEventsInOrder(response.id(), "charge.succeeded");
    }

    @Test
    void createsDeclinedChargeForCardEndingIn1111() {
        ChargeResponse response = chargeService.createCharge(
                new CreateChargeRequest(1_000L, "NGN", "4242424211110000", null),
                null);

        assertEquals("FAILED", response.status());
        assertEquals("card_declined", response.failureCode());
        assertEquals("The card was declined.", response.failureMessage());
        verifyTwoEventsInOrder(response.id(), "charge.failed");
    }

    @Test
    void createsInsufficientFundsChargeForCardEndingIn2222() {
        ChargeResponse response = chargeService.createCharge(
                new CreateChargeRequest(1_000L, "NGN", "4242424222220000", null),
                null);

        assertEquals("FAILED", response.status());
        assertEquals("insufficient_funds", response.failureCode());
        verifyTwoEventsInOrder(response.id(), "charge.failed");
    }

    @Test
    void createsSuccessfulChargeForAnyOtherCard() {
        ChargeResponse response = chargeService.createCharge(
                new CreateChargeRequest(1_000L, "NGN", "4242424242424242", null),
                null);

        assertEquals("SUCCEEDED", response.status());
        verifyTwoEventsInOrder(response.id(), "charge.succeeded");
    }

    @Test
    void retrievesExistingCharge() {
        UUID id = UUID.randomUUID();
        Charge charge = Charge.create(id, 1_000L, "NGN", "0000", null, null);
        charge.markSucceeded();
        when(chargeRepository.findById(id)).thenReturn(Optional.of(charge));

        ChargeResponse response = chargeService.getCharge(id);

        assertEquals(id, response.id());
        assertEquals("SUCCEEDED", response.status());
    }

    @Test
    void throwsResourceNotFoundForUnknownCharge() {
        UUID id = UUID.randomUUID();
        when(chargeRepository.findById(id)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> chargeService.getCharge(id));
        verifyNoInteractions(eventLedgerService);
    }

    private void verifyTwoEventsInOrder(UUID chargeId, String terminalEventType) {
        InOrder order = inOrder(eventLedgerService);
        order.verify(eventLedgerService).appendEvent(eq("CHARGE"), eq(chargeId),
                eq("charge.created"), any());
        order.verify(eventLedgerService).appendEvent(eq("CHARGE"), eq(chargeId),
                eq(terminalEventType), any());
    }
}
