package com.payments.service;

import com.payments.domain.Charge;
import com.payments.domain.ChargeStatus;
import com.payments.dto.request.CreateChargeRequest;
import com.payments.dto.response.ChargeResponse;
import com.payments.exception.ResourceNotFoundException;
import com.payments.repository.ChargeRepository;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ChargeService {

    private static final String ENTITY_TYPE = "CHARGE";
    private static final String CARD_DECLINED = "card_declined";
    private static final String INSUFFICIENT_FUNDS = "insufficient_funds";

    private final ChargeRepository chargeRepository;
    private final EventLedgerService eventLedgerService;

    public ChargeService(ChargeRepository chargeRepository, EventLedgerService eventLedgerService) {
        this.chargeRepository = chargeRepository;
        this.eventLedgerService = eventLedgerService;
    }

    @Transactional
    public ChargeResponse createCharge(CreateChargeRequest request, String idempotencyKey) {
        UUID chargeId = UUID.randomUUID();
        String currency = request.currency() == null || request.currency().isBlank()
                ? "NGN"
                : request.currency();
        Charge charge = Charge.create(
                chargeId,
                request.amountInKobo(),
                currency,
                request.cardNumber(),
                request.description(),
                idempotencyKey);

        applySimulationOutcome(charge, request.cardNumber());
        Charge savedCharge = chargeRepository.save(charge);
        Map<String, Object> payload = eventPayload(savedCharge);

        eventLedgerService.appendEvent(ENTITY_TYPE, savedCharge.getId(), "charge.created", payload);
        String terminalEventType = savedCharge.getStatus() == ChargeStatus.SUCCEEDED
                ? "charge.succeeded"
                : "charge.failed";
        eventLedgerService.appendEvent(ENTITY_TYPE, savedCharge.getId(), terminalEventType, payload);

        return toResponse(savedCharge);
    }

    @Transactional(readOnly = true)
    public ChargeResponse getCharge(UUID id) {
        return chargeRepository.findById(id)
                .map(ChargeService::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Charge not found: " + id));
    }

    private static void applySimulationOutcome(Charge charge, String cardNumber) {
        if (cardNumber.endsWith("1111") || cardNumber.endsWith("11110000")) {
            charge.markFailed(CARD_DECLINED, "The card was declined.");
        } else if (cardNumber.endsWith("2222") || cardNumber.endsWith("22220000")) {
            charge.markFailed(INSUFFICIENT_FUNDS, "The card has insufficient funds.");
        } else {
            charge.markSucceeded();
        }
    }

    private static Map<String, Object> eventPayload(Charge charge) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", charge.getId());
        payload.put("amountInKobo", charge.getAmountInKobo());
        payload.put("currency", charge.getCurrency());
        payload.put("status", charge.getStatus().name());
        if (charge.getFailureCode() != null) {
            payload.put("failureCode", charge.getFailureCode());
            payload.put("failureMessage", charge.getFailureMessage());
        }
        return payload;
    }

    private static ChargeResponse toResponse(Charge charge) {
        return new ChargeResponse(
                charge.getId(),
                charge.getAmountInKobo(),
                charge.getCurrency(),
                charge.getCardLastFour(),
                charge.getDescription(),
                charge.getStatus().name(),
                charge.getFailureCode(),
                charge.getFailureMessage(),
                charge.getCreatedAt());
    }
}
