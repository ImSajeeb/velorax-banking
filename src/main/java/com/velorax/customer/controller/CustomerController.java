package com.velorax.customer.controller;

import com.velorax.common.response.ApiResponse;
import com.velorax.common.response.PagedResponse;
import com.velorax.customer.dto.CreateCustomerRequest;
import com.velorax.customer.dto.CustomerResponse;
import com.velorax.customer.dto.UpdateCustomerRequest;
import com.velorax.customer.dto.UpdateCustomerStatusRequest;
import com.velorax.customer.entity.CustomerStatus;
import com.velorax.customer.service.CustomerService;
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
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST API endpoints for managing VeloraX customer profiles.
 */
@RestController
@RequestMapping("/api/v1/customers")
@Tag(name = "Customers", description = "Customer registration, lookup, profile updates, and status management")
public class CustomerController {

    private final CustomerService customerService;

    public CustomerController(CustomerService customerService) {
        this.customerService = customerService;
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Register a new customer profile (Admin only)")
    public ResponseEntity<ApiResponse<CustomerResponse>> createCustomer(
            @Valid @RequestBody CreateCustomerRequest request) {
        CustomerResponse response = customerService.createCustomer(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Customer created successfully", response));
    }

    @GetMapping("/me")
    @Operation(summary = "Retrieve the current user's customer profile")
    public ResponseEntity<ApiResponse<CustomerResponse>> getMyProfile() {
        return ResponseEntity.ok(ApiResponse.ok(customerService.getMyProfile()));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Retrieve a customer profile by ID (Admin or profile owner)")
    public ResponseEntity<ApiResponse<CustomerResponse>> getCustomer(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok(customerService.getCustomerById(id)));
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "List and search customers with pagination (Admin only)")
    public ResponseEntity<ApiResponse<PagedResponse<CustomerResponse>>> listCustomers(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) CustomerStatus status,
            @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.ASC) Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.ok(customerService.listCustomers(query, status, pageable)));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update customer profile information (Admin or profile owner)")
    public ResponseEntity<ApiResponse<CustomerResponse>> updateCustomer(
            @PathVariable Long id,
            @Valid @RequestBody UpdateCustomerRequest request) {
        return ResponseEntity.ok(ApiResponse.ok("Customer updated successfully",
                customerService.updateCustomer(id, request)));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Activate, deactivate, or suspend a customer profile (Admin only)")
    public ResponseEntity<ApiResponse<CustomerResponse>> updateCustomerStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateCustomerStatusRequest request) {
        return ResponseEntity.ok(ApiResponse.ok("Customer status updated successfully",
                customerService.updateStatus(id, request)));
    }
}
