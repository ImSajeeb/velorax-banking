package com.velorax.account.controller;

import com.velorax.account.dto.AccountRequestResponse;
import com.velorax.account.dto.CreateAccountRequestDto;
import com.velorax.account.dto.ReviewAccountRequestDto;
import com.velorax.account.entity.AccountRequestStatus;
import com.velorax.account.service.AccountRequestService;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for customer account opening requests and admin approval/rejection.
 */
@RestController
@RequestMapping("/api/v1/account-requests")
@Tag(name = "Account Requests", description = "Customer requests to open new bank accounts and admin approvals")
public class AccountRequestController {

    private final AccountRequestService accountRequestService;

    public AccountRequestController(AccountRequestService accountRequestService) {
        this.accountRequestService = accountRequestService;
    }

    @PostMapping
    @Operation(summary = "Submit a request to open a new bank account (requires admin approval)")
    public ResponseEntity<ApiResponse<AccountRequestResponse>> submitRequest(
            @Valid @RequestBody CreateAccountRequestDto request) {
        AccountRequestResponse response = accountRequestService.submitRequest(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Account opening request submitted for admin approval", response));
    }

    @GetMapping("/mine")
    @Operation(summary = "List the current customer's account opening requests")
    public ResponseEntity<ApiResponse<PagedResponse<AccountRequestResponse>>> listMyRequests(
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.ok(accountRequestService.listMyRequests(pageable)));
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "List all customer account opening requests (Admin only)")
    public ResponseEntity<ApiResponse<PagedResponse<AccountRequestResponse>>> listAllRequests(
            @RequestParam(required = false) AccountRequestStatus status,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.ok(accountRequestService.listAllRequests(status, pageable)));
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Approve a pending account request and open the bank account (Admin only)")
    public ResponseEntity<ApiResponse<AccountRequestResponse>> approve(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) ReviewAccountRequestDto request) {
        return ResponseEntity.ok(ApiResponse.ok("Account request approved and account opened",
                accountRequestService.approve(id, request)));
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Reject a pending account request with a reason (Admin only)")
    public ResponseEntity<ApiResponse<AccountRequestResponse>> reject(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) ReviewAccountRequestDto request) {
        return ResponseEntity.ok(ApiResponse.ok("Account request rejected",
                accountRequestService.reject(id, request)));
    }
}
