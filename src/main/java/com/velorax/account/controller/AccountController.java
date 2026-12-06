package com.velorax.account.controller;

import com.velorax.account.dto.AccountBalanceResponse;
import com.velorax.account.dto.AccountResponse;
import com.velorax.account.dto.CreateAccountRequest;
import com.velorax.account.dto.DeleteAccountRequest;
import com.velorax.account.dto.UpdateAccountStatusRequest;
import com.velorax.account.service.AccountService;
import com.velorax.common.response.ApiResponse;
import com.velorax.common.response.PagedResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for opening, inspecting, and managing bank accounts.
 */
@RestController
@RequestMapping("/api/v1/accounts")
@Tag(name = "Accounts", description = "Bank account creation, balance checks, and status management")
public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Open a new savings or current bank account directly (Admin only; customers must submit /api/v1/account-requests)")
    public ResponseEntity<ApiResponse<AccountResponse>> openAccount(
            @Valid @RequestBody CreateAccountRequest request) {
        AccountResponse response = accountService.openAccount(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Account opened successfully", response));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Retrieve account details by ID (Admin or account owner)")
    public ResponseEntity<ApiResponse<AccountResponse>> getAccount(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok(accountService.getAccount(id)));
    }

    @GetMapping
    @Operation(summary = "List bank accounts with pagination")
    public ResponseEntity<ApiResponse<PagedResponse<AccountResponse>>> listAccounts(
            @RequestParam(required = false) Long customerId,
            @RequestParam(defaultValue = "false") boolean mineOnly,
            @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.ASC) Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.ok(accountService.listAccounts(customerId, mineOnly, pageable)));
    }

    @GetMapping("/{id}/balance")
    @Operation(summary = "Retrieve account balance reconciled against the double-entry ledger")
    public ResponseEntity<ApiResponse<AccountBalanceResponse>> getBalance(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok(accountService.getBalance(id)));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Freeze, activate, or close a bank account (Admin only)")
    public ResponseEntity<ApiResponse<AccountResponse>> updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateAccountStatusRequest request) {
        return ResponseEntity.ok(ApiResponse.ok("Account status updated successfully",
                accountService.updateStatus(id, request)));
    }

    @GetMapping("/deleted")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "List soft-deleted bank accounts awaiting recovery or audit review (Admin only)")
    public ResponseEntity<ApiResponse<PagedResponse<AccountResponse>>> listDeletedAccounts(
            @PageableDefault(size = 20, sort = "deletedAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.ok(accountService.listDeletedAccounts(pageable)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Soft-delete a bank account so it is hidden from the customer but recoverable by Admin (Admin only)")
    public ResponseEntity<ApiResponse<AccountResponse>> softDeleteAccount(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) DeleteAccountRequest request) {
        return ResponseEntity.ok(ApiResponse.ok("Account moved to deleted archive",
                accountService.softDeleteAccount(id, request)));
    }

    @PostMapping("/{id}/recover")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Recover a soft-deleted bank account back to active customer visibility (Admin only)")
    public ResponseEntity<ApiResponse<AccountResponse>> recoverAccount(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok("Account recovered successfully",
                accountService.recoverAccount(id)));
    }
}
