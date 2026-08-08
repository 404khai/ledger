package com.payments.service;

import com.payments.domain.Charge;
import com.payments.domain.ChargeStatus;
import com.payments.domain.Refund;
import com.payments.dto.request.CreateRefundRequest;
import com.payments.dto.response.RefundResponse;
import com.payments.exception.InvalidRequestException;
import com.payments.exception.ResourceNotFoundException;
import com.payments.repository.ChargeRepository;
import com.payments.repository.RefundRepository;
import java.math.BigInteger;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RefundService {

    private static final String ENTITY_TYPE = "REFUND";

    private final ChargeRepository chargeRepository;
    private final RefundRepository refundRepository;
    private final EventLedgerService eventLedgerService;

    public RefundService(ChargeRepository chargeRepository, RefundRepository refundRepository,
                         EventLedgerService eventLedgerService) {
        this.chargeRepository = chargeRepository;
        this.refundRepository = refundRepository;
        this.eventLedgerService = eventLedgerService;
    }

    @Transactional
    public RefundResponse createRefund(CreateRefundRequest request) {
        if (request == null || request.chargeId() == null
                || request.amountInKobo() == null || request.amountInKobo() <= 0) {
            throw new InvalidRequestException("Refund chargeId and a positive amountInKobo are required");
        }

        Charge charge = chargeRepository.findById(request.chargeId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Charge not found: " + request.chargeId()));
        if (charge.getStatus() != ChargeStatus.SUCCEEDED) {
            throw new InvalidRequestException(
                    "charge_not_succeeded", "Charge must be succeeded before it can be refunded");
        }

        Long refundedAmount = refundRepository.sumAmountByChargeId(request.chargeId());
        BigInteger totalRefunded = BigInteger.valueOf(refundedAmount == null ? 0L : refundedAmount)
                .add(BigInteger.valueOf(request.amountInKobo()));
        if (totalRefunded.compareTo(BigInteger.valueOf(charge.getAmountInKobo())) > 0) {
            throw new InvalidRequestException(
                    "charge_already_refunded", "Refund amount exceeds the charge amount");
        }

        Refund refund = Refund.create(UUID.randomUUID(), request.chargeId(),
                request.amountInKobo(), request.reason());
        refund.markSucceeded();
        Refund savedRefund = refundRepository.save(refund);
        Map<String, Object> payload = eventPayload(savedRefund);

        eventLedgerService.appendEvent(ENTITY_TYPE, savedRefund.getId(), "refund.created", payload);
        eventLedgerService.appendEvent(ENTITY_TYPE, savedRefund.getId(), "refund.succeeded", payload);

        return toResponse(savedRefund);
    }

    @Transactional(readOnly = true)
    public RefundResponse getRefund(UUID id) {
        return refundRepository.findById(id)
                .map(RefundService::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Refund not found: " + id));
    }

    private static Map<String, Object> eventPayload(Refund refund) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", refund.getId());
        payload.put("chargeId", refund.getChargeId());
        payload.put("amountInKobo", refund.getAmountInKobo());
        payload.put("reason", refund.getReason());
        payload.put("status", refund.getStatus().name());
        return payload;
    }

    private static RefundResponse toResponse(Refund refund) {
        return new RefundResponse(
                refund.getId(),
                refund.getChargeId(),
                refund.getAmountInKobo(),
                refund.getReason(),
                refund.getStatus().name(),
                refund.getCreatedAt());
    }
}
