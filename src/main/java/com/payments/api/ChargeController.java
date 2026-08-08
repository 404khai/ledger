package com.payments.api;

import com.payments.dto.request.CreateChargeRequest;
import com.payments.dto.response.ChargeResponse;
import com.payments.dto.response.PaymentEventResponse;
import com.payments.service.ChargeService;
import com.payments.service.EventLedgerService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/charges")
public class ChargeController {

    private final ChargeService chargeService;
    private final EventLedgerService eventLedgerService;

    public ChargeController(ChargeService chargeService, EventLedgerService eventLedgerService) {
        this.chargeService = chargeService;
        this.eventLedgerService = eventLedgerService;
    }

    @Operation(summary = "Create a charge", description = "Creates and simulates a payment charge.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Charge created"),
            @ApiResponse(responseCode = "400", description = "Invalid request"),
            @ApiResponse(responseCode = "401", description = "Authentication failed")
    })
    @PostMapping
    public ResponseEntity<ChargeResponse> createCharge(
            @Valid @RequestBody CreateChargeRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        return ResponseEntity.ok(chargeService.createCharge(request, idempotencyKey));
    }

    @Operation(summary = "Retrieve a charge")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Charge retrieved"),
            @ApiResponse(responseCode = "401", description = "Authentication failed"),
            @ApiResponse(responseCode = "404", description = "Charge not found")
    })
    @GetMapping("/{id}")
    public ResponseEntity<ChargeResponse> getCharge(
            @Parameter(description = "Charge identifier") @PathVariable UUID id) {
        return ResponseEntity.ok(chargeService.getCharge(id));
    }

    @Operation(summary = "List charge ledger events")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Ledger events retrieved"),
            @ApiResponse(responseCode = "401", description = "Authentication failed")
    })
    @GetMapping("/{id}/events")
    public ResponseEntity<List<PaymentEventResponse>> getChargeEvents(
            @Parameter(description = "Charge identifier") @PathVariable UUID id) {
        return ResponseEntity.ok(eventLedgerService.getEventsForEntity(id, "CHARGE"));
    }
}
