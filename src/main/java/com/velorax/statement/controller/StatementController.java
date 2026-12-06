package com.velorax.statement.controller;

import com.velorax.common.exception.BusinessException;
import com.velorax.common.response.ApiResponse;
import com.velorax.statement.dto.AccountStatementResponse;
import com.velorax.statement.service.StatementService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;

@RestController
@RequestMapping("/api/v1/accounts/{accountId}/statement")
@Tag(name = "Statements", description = "Account statement generation and CSV/PDF export")
public class StatementController {

    // Stop at .999s instead of LocalTime.MAX so MySQL DATETIME(6) does not round up past midnight.
    private static final LocalTime END_OF_DAY_MILLIS = LocalTime.of(23, 59, 59, 999_000_000);

    private final StatementService statementService;

    public StatementController(StatementService statementService) {
        this.statementService = statementService;
    }

    @GetMapping
    @Operation(summary = "Generate a JSON account statement for a date range")
    public ResponseEntity<ApiResponse<AccountStatementResponse>> getStatement(
            @PathVariable Long accountId,
            @Parameter(description = "Start date (yyyy-MM-dd) or ISO timestamp")
            @RequestParam(required = false) String from,
            @Parameter(description = "End date (yyyy-MM-dd) or ISO timestamp")
            @RequestParam(required = false) String to) {
        return ResponseEntity.ok(ApiResponse.ok(
                statementService.generateStatement(accountId, parseBoundary(from, false), parseBoundary(to, true))));
    }

    @GetMapping(value = "/csv", produces = "text/csv")
    @Operation(summary = "Export account statement as CSV")
    public ResponseEntity<byte[]> exportCsv(
            @PathVariable Long accountId,
            @Parameter(description = "Start date (yyyy-MM-dd) or ISO timestamp")
            @RequestParam(required = false) String from,
            @Parameter(description = "End date (yyyy-MM-dd) or ISO timestamp")
            @RequestParam(required = false) String to) {
        byte[] csv = statementService.exportCsv(accountId, parseBoundary(from, false), parseBoundary(to, true));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=statement-account-" + accountId + ".csv")
                .contentType(MediaType.parseMediaType("text/csv"))
                .body(csv);
    }

    @GetMapping(value = "/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @Operation(summary = "Export account statement as PDF")
    public ResponseEntity<byte[]> exportPdf(
            @PathVariable Long accountId,
            @Parameter(description = "Start date (yyyy-MM-dd) or ISO timestamp")
            @RequestParam(required = false) String from,
            @Parameter(description = "End date (yyyy-MM-dd) or ISO timestamp")
            @RequestParam(required = false) String to) {
        byte[] pdf = statementService.exportPdf(accountId, parseBoundary(from, false), parseBoundary(to, true));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=statement-account-" + accountId + ".pdf")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf);
    }

    private Instant parseBoundary(String value, boolean endOfDay) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        try {
            if (trimmed.length() == 10 && !trimmed.contains("T")) {
                LocalDate date = LocalDate.parse(trimmed);
                return date.atTime(endOfDay ? END_OF_DAY_MILLIS : LocalTime.MIN).toInstant(ZoneOffset.UTC);
            }
            return Instant.parse(trimmed);
        } catch (DateTimeParseException ex) {
            throw new BusinessException("INVALID_DATE_FORMAT", "Use yyyy-MM-dd date format (for example, 2026-12-06)");
        }
    }
}
