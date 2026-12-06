package com.velorax.audit.controller;

import com.velorax.audit.dto.AuditLogResponse;
import com.velorax.audit.repository.AuditLogRepository;
import com.velorax.common.response.ApiResponse;
import com.velorax.common.response.PagedResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Administrative REST endpoint for inspecting platform audit logs.
 */
@RestController
@RequestMapping("/api/v1/audit-logs")
@Tag(name = "Audit Logs", description = "Administrative audit trail endpoints")
public class AuditController {

    private final AuditLogRepository auditLogRepository;

    public AuditController(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "List paginated platform audit logs (Admin only)")
    public ResponseEntity<ApiResponse<PagedResponse<AuditLogResponse>>> listAuditLogs(
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        Page<AuditLogResponse> page = auditLogRepository.findAll(pageable).map(AuditLogResponse::from);
        return ResponseEntity.ok(ApiResponse.ok(PagedResponse.from(page)));
    }
}
