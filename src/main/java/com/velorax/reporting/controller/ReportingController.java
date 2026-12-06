package com.velorax.reporting.controller;

import com.velorax.common.response.ApiResponse;
import com.velorax.reporting.dto.CustomerAccountSummaryItem;
import com.velorax.reporting.dto.DailyVolumeItem;
import com.velorax.reporting.dto.MonthlySummaryResponse;
import com.velorax.reporting.dto.ReconciliationReportResponse;
import com.velorax.reporting.dto.StatusSummaryItem;
import com.velorax.reporting.service.ReportingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

/**
 * REST endpoints for financial summaries, daily transaction volume, and ledger reconciliation.
 */
@RestController
@RequestMapping("/api/v1/reports")
@Tag(name = "Reporting", description = "Financial summaries, daily volume, and balance reconciliation reports")
public class ReportingController {

    private final ReportingService reportingService;
    private final Clock clock;

    public ReportingController(ReportingService reportingService, Clock clock) {
        this.reportingService = reportingService;
        this.clock = clock;
    }

    @GetMapping("/monthly-summary")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Generate monthly deposit, withdrawal, and transfer summary (Admin only)")
    public ResponseEntity<ApiResponse<MonthlySummaryResponse>> getMonthlySummary(
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer month) {
        LocalDate now = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        int resolvedYear = year != null ? year : now.getYear();
        int resolvedMonth = month != null ? month : now.getMonthValue();
        return ResponseEntity.ok(ApiResponse.ok(reportingService.getMonthlySummary(resolvedYear, resolvedMonth)));
    }

    @GetMapping("/customer-accounts/{customerId}")
    @Operation(summary = "Retrieve customer account summary with ledger reconciliation")
    public ResponseEntity<ApiResponse<List<CustomerAccountSummaryItem>>> getCustomerAccountSummary(
            @PathVariable Long customerId) {
        return ResponseEntity.ok(ApiResponse.ok(reportingService.getCustomerAccountSummary(customerId)));
    }

    @GetMapping("/daily-volume")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Retrieve daily posted transaction counts and volume (Admin only)")
    public ResponseEntity<ApiResponse<List<DailyVolumeItem>>> getDailyVolume(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        return ResponseEntity.ok(ApiResponse.ok(reportingService.getDailyVolume(from, to)));
    }

    @GetMapping("/status-summary")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Retrieve transaction counts and totals grouped by status (Admin only)")
    public ResponseEntity<ApiResponse<List<StatusSummaryItem>>> getStatusSummary() {
        return ResponseEntity.ok(ApiResponse.ok(reportingService.getStatusSummary()));
    }

    @GetMapping("/reconciliation")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Verify stored account balances against double-entry ledger totals (Admin only)")
    public ResponseEntity<ApiResponse<ReconciliationReportResponse>> getReconciliationReport() {
        return ResponseEntity.ok(ApiResponse.ok(reportingService.getReconciliationReport()));
    }
}
