package com.payments.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.payments.domain.Charge;
import com.payments.domain.Refund;
import com.payments.dto.request.CreateRefundRequest;
import com.payments.dto.response.RefundResponse;
import com.payments.exception.InvalidRequestException;
import com.payments.exception.ResourceNotFoundException;
import com.payments.repository.ChargeRepository;
import com.payments.repository.RefundRepository;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RefundServiceTest {

    @Mock
    private ChargeRepository chargeRepository;

    @Mock
    private RefundRepository refundRepository;

    @Mock
    private EventLedgerService eventLedgerService;

    private RefundService refundService;

    @BeforeEach
    void setUp() {
        refundService = new RefundService(chargeRepository, refundRepository, eventLedgerService);
        lenient().when(refundRepository.save(any(Refund.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        lenient().when(refundRepository.sumAmountByChargeId(any(UUID.class))).thenReturn(0L);
    }

    @Test
    void createsFullRefundForSucceededCharge() {
        UUID chargeId = UUID.randomUUID();
        Charge charge = succeededCharge(chargeId, 1_000L);
        when(chargeRepository.findById(chargeId)).thenReturn(Optional.of(charge));

        RefundResponse response = refundService.createRefund(
                new CreateRefundRequest(chargeId, 1_000L, "Customer request"));

        assertEquals(chargeId, response.chargeId());
        assertEquals(1_000L, response.amountInKobo());
        assertEquals("SUCCEEDED", response.status());
        verifyRefundEvents();
    }

    @Test
    void allowsPartialRefundWithinRemainingAmount() {
        UUID chargeId = UUID.randomUUID();
        Charge charge = succeededCharge(chargeId, 1_000L);
        when(chargeRepository.findById(chargeId)).thenReturn(Optional.of(charge));
        when(refundRepository.sumAmountByChargeId(chargeId)).thenReturn(400L);

        RefundResponse response = refundService.createRefund(
                new CreateRefundRequest(chargeId, 600L, "Partial refund"));

        assertEquals(600L, response.amountInKobo());
        assertEquals("SUCCEEDED", response.status());
    }

    @Test
    void rejectsRefundThatExceedsChargeAmount() {
        UUID chargeId = UUID.randomUUID();
        Charge charge = succeededCharge(chargeId, 1_000L);
        when(chargeRepository.findById(chargeId)).thenReturn(Optional.of(charge));
        when(refundRepository.sumAmountByChargeId(chargeId)).thenReturn(600L);

        InvalidRequestException exception = assertThrows(InvalidRequestException.class,
                () -> refundService.createRefund(new CreateRefundRequest(chargeId, 401L, null)));

        assertEquals("charge_already_refunded", exception.getCode());
        assertEquals("Refund amount exceeds the charge amount", exception.getMessage());
        verifyNoInteractions(eventLedgerService);
    }

    @Test
    void rejectsRefundForFailedCharge() {
        UUID chargeId = UUID.randomUUID();
        Charge charge = Charge.create(chargeId, 1_000L, "NGN", "1111", null, null);
        charge.markFailed("card_declined", "Declined");
        when(chargeRepository.findById(chargeId)).thenReturn(Optional.of(charge));

        InvalidRequestException exception = assertThrows(InvalidRequestException.class,
                () -> refundService.createRefund(new CreateRefundRequest(chargeId, 100L, null)));

        assertEquals("charge_not_succeeded", exception.getCode());
        verifyNoInteractions(refundRepository, eventLedgerService);
    }

    @Test
    void rejectsMissingOrNonPositiveRefundRequest() {
        InvalidRequestException exception = assertThrows(InvalidRequestException.class,
                () -> refundService.createRefund(new CreateRefundRequest(null, 0L, null)));

        assertEquals("invalid_request", exception.getCode());
        verifyNoInteractions(chargeRepository, refundRepository, eventLedgerService);
    }

    @Test
    void throwsResourceNotFoundForUnknownRefund() {
        UUID refundId = UUID.randomUUID();
        when(refundRepository.findById(refundId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> refundService.getRefund(refundId));
    }

    @Test
    void retrievesExistingRefund() {
        UUID refundId = UUID.randomUUID();
        UUID chargeId = UUID.randomUUID();
        Refund refund = Refund.create(chargeId, 250L, "Partial refund");
        refund.markSucceeded();
        when(refundRepository.findById(refundId)).thenReturn(Optional.of(refund));

        RefundResponse response = refundService.getRefund(refundId);

        assertEquals(chargeId, response.chargeId());
        assertEquals(250L, response.amountInKobo());
        assertEquals("Partial refund", response.reason());
    }

    private static Charge succeededCharge(UUID id, long amountInKobo) {
        Charge charge = Charge.create(id, amountInKobo, "NGN", "0000", null, null);
        charge.markSucceeded();
        return charge;
    }

    private void verifyRefundEvents() {
        InOrder order = inOrder(eventLedgerService);
        order.verify(eventLedgerService).appendEvent(eq("REFUND"), any(UUID.class),
                eq("refund.created"), any());
        order.verify(eventLedgerService).appendEvent(eq("REFUND"), any(UUID.class),
                eq("refund.succeeded"), any());
    }
}
