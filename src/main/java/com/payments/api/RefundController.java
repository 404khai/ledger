package com.payments.api;

import com.payments.dto.request.CreateRefundRequest;
import com.payments.dto.response.RefundResponse;
import com.payments.service.RefundService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/refunds")
public class RefundController {

    private final RefundService refundService;

    public RefundController(RefundService refundService) {
        this.refundService = refundService;
    }

    @Operation(summary = "Create a refund", description = "Refunds all or part of a succeeded charge.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Refund created"),
            @ApiResponse(responseCode = "400", description = "Invalid refund request"),
            @ApiResponse(responseCode = "401", description = "Authentication failed"),
            @ApiResponse(responseCode = "404", description = "Charge not found")
    })
    @PostMapping
    public ResponseEntity<RefundResponse> createRefund(
            @Valid @RequestBody CreateRefundRequest request) {
        return ResponseEntity.ok(refundService.createRefund(request));
    }

    @Operation(summary = "Retrieve a refund")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Refund retrieved"),
            @ApiResponse(responseCode = "401", description = "Authentication failed"),
            @ApiResponse(responseCode = "404", description = "Refund not found")
    })
    @GetMapping("/{id}")
    public ResponseEntity<RefundResponse> getRefund(
            @Parameter(description = "Refund identifier") @PathVariable UUID id) {
        return ResponseEntity.ok(refundService.getRefund(id));
    }
}
