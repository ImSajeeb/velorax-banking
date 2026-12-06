package com.velorax.audit.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.velorax.audit.entity.AuditLog;
import com.velorax.audit.repository.AuditLogRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

/**
 * Records structured administrative actions in the {@code audit_logs} table.
 */
@Service
public class AuditService {

    private final AuditLogRepository auditLogRepository;
    private final ObjectMapper objectMapper;

    public AuditService(AuditLogRepository auditLogRepository, ObjectMapper objectMapper) {
        this.auditLogRepository = auditLogRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void record(Long actorUserId, String action, String entityType, String entityId, Map<String, Object> details) {
        String jsonDetails = null;
        if (details != null && !details.isEmpty()) {
            try {
                jsonDetails = objectMapper.writeValueAsString(details);
            } catch (JsonProcessingException ignored) {
                jsonDetails = null;
            }
        }
        auditLogRepository.save(new AuditLog(actorUserId, action, entityType, entityId, jsonDetails));
    }
}
