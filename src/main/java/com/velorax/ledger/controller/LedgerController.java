package com.velorax.ledger.controller;

import com.velorax.common.response.ApiResponse;
import com.velorax.ledger.dto.TransactionLedgerResponse;
import com.velorax.ledger.service.LedgerService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for inspecting immutable double-entry ledger records.
 */
@RestController
@RequestMapping("/api/v1/ledger")
@Tag(name = "Ledger", description = "Double-entry ledger audit and verification endpoints")
public class LedgerController {

    private final LedgerService ledgerService;

    public LedgerController(LedgerService ledgerService) {
        this.ledgerService = ledgerService;
    }

    @GetMapping("/transactions/{reference}")
    @Operation(summary = "Retrieve balanced debit and credit ledger entries for a transaction reference")
    public ResponseEntity<ApiResponse<TransactionLedgerResponse>> getTransactionLedger(
            @PathVariable String reference) {
        return ResponseEntity.ok(ApiResponse.ok(ledgerService.getTransactionLedger(reference)));
    }
}
