package com.velorax.transaction.controller;

import com.velorax.common.response.ApiResponse;
import com.velorax.common.response.PagedResponse;
import com.velorax.transaction.dto.DepositRequest;
import com.velorax.transaction.dto.ReversalRequest;
import com.velorax.transaction.dto.TransactionResponse;
import com.velorax.transaction.dto.TransferRequest;
import com.velorax.transaction.dto.WithdrawalRequest;
import com.velorax.transaction.entity.TransactionStatus;
import com.velorax.transaction.entity.TransactionType;
import com.velorax.transaction.service.TransactionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

/**
 * REST endpoints for deposits, withdrawals, transfers, reversals, and transaction history queries.
 */
@RestController
@RequestMapping("/api/v1/transactions")
@Tag(name = "Transactions", description = "Idempotent financial operations and transaction history")
public class TransactionController {

    private final TransactionService transactionService;

    public TransactionController(TransactionService transactionService) {
        this.transactionService = transactionService;
    }

    @PostMapping("/deposit")
    @Operation(summary = "Deposit funds into an active bank account")
    public ResponseEntity<ApiResponse<TransactionResponse>> deposit(
            @Parameter(description = "Unique client-generated idempotency key", required = true)
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody DepositRequest request) {
        TransactionResponse response = transactionService.deposit(idempotencyKey, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Deposit posted successfully", response));
    }

    @PostMapping("/withdrawal")
    @Operation(summary = "Withdraw funds from an active bank account")
    public ResponseEntity<ApiResponse<TransactionResponse>> withdraw(
            @Parameter(description = "Unique client-generated idempotency key", required = true)
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody WithdrawalRequest request) {
        TransactionResponse response = transactionService.withdraw(idempotencyKey, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Withdrawal posted successfully", response));
    }

    @PostMapping("/transfer")
    @Operation(summary = "Transfer funds atomically between two active bank accounts")
    public ResponseEntity<ApiResponse<TransactionResponse>> transfer(
            @Parameter(description = "Unique client-generated idempotency key", required = true)
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody TransferRequest request) {
        TransactionResponse response = transactionService.transfer(idempotencyKey, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Transfer posted successfully", response));
    }

    @PostMapping("/{reference}/reverse")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Reverse a posted financial transaction with offsetting ledger entries (Admin only)")
    public ResponseEntity<ApiResponse<TransactionResponse>> reverse(
            @PathVariable String reference,
            @Valid @RequestBody ReversalRequest request) {
        TransactionResponse response = transactionService.reverse(reference, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Transaction reversed successfully", response));
    }

    @GetMapping("/{reference}")
    @Operation(summary = "Retrieve a transaction by its unique reference")
    public ResponseEntity<ApiResponse<TransactionResponse>> getByReference(@PathVariable String reference) {
        return ResponseEntity.ok(ApiResponse.ok(transactionService.getByReference(reference)));
    }

    @GetMapping("/history")
    @Operation(summary = "Query paginated transaction history with optional filters")
    public ResponseEntity<ApiResponse<PagedResponse<TransactionResponse>>> getHistory(
            @RequestParam(required = false) String accountNumber,
            @RequestParam(required = false) TransactionType type,
            @RequestParam(required = false) TransactionStatus status,
            @RequestParam(required = false) String reference,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "false") boolean mineOnly,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.ok(
                transactionService.getHistory(accountNumber, type, status, reference, from, to, mineOnly, pageable)));
    }
}
