package com.velorax.transaction.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.velorax.common.exception.BusinessException;
import com.velorax.common.exception.ConflictException;
import com.velorax.transaction.entity.IdempotencyKey;
import com.velorax.transaction.entity.IdempotencyStatus;
import com.velorax.transaction.repository.IdempotencyKeyRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.Optional;

@Service
public class IdempotencyService {

    private final IdempotencyKeyRepository repository;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final long ttlHours;
    private final TransactionTemplate requiresNewTx;

    public IdempotencyService(
            IdempotencyKeyRepository repository,
            ObjectMapper objectMapper,
            Clock clock,
            @Value("${velorax.idempotency.ttl-hours:24}") long ttlHours,
            PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.ttlHours = ttlHours;
        // Isolate key reservation/failure tracking so status persists even if the outer financial tx rolls back.
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public <T> AcquireResult<T> acquireOrReplay(
            Long userId,
            String idempotencyKey,
            String endpoint,
            Object requestPayload,
            Class<T> responseType) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new BusinessException("INVALID_IDEMPOTENCY_KEY", "Idempotency-Key header must not be blank");
        }
        String trimmedKey = idempotencyKey.trim();
        if (trimmedKey.length() > 128) {
            throw new BusinessException("INVALID_IDEMPOTENCY_KEY",
                    "Idempotency-Key header must not exceed 128 characters");
        }

        String requestHash = hashRequest(requestPayload);

        try {
            return requiresNewTx.execute(status ->
                    tryAcquireInTransaction(userId, trimmedKey, endpoint, requestHash, responseType));
        } catch (DataIntegrityViolationException concurrentInsert) {
            return requiresNewTx.execute(status ->
                    tryAcquireInTransaction(userId, trimmedKey, endpoint, requestHash, responseType));
        }
    }

    public void markCompleted(Long recordId, int httpStatus, Object responsePayload, Long transactionId) {
        IdempotencyKey keyRecord = repository.findById(recordId)
                .orElseThrow(() -> new IllegalStateException("Idempotency record not found: " + recordId));
        keyRecord.setStatus(IdempotencyStatus.COMPLETED);
        keyRecord.setResponseStatus(httpStatus);
        keyRecord.setResponseBody(toJson(responsePayload));
        keyRecord.setTransactionId(transactionId);
        repository.save(keyRecord);
    }

    public void markFailed(Long recordId) {
        if (recordId == null) {
            return;
        }
        requiresNewTx.executeWithoutResult(status ->
                repository.findById(recordId).ifPresent(record -> {
                    if (record.getStatus() == IdempotencyStatus.IN_PROGRESS) {
                        record.setStatus(IdempotencyStatus.FAILED);
                        repository.save(record);
                    }
                })
        );
    }

    private <T> AcquireResult<T> tryAcquireInTransaction(
            Long userId,
            String key,
            String endpoint,
            String requestHash,
            Class<T> responseType) {
        Instant now = clock.instant();
        Instant expiresAt = now.plus(ttlHours, ChronoUnit.HOURS);

        Optional<IdempotencyKey> existingOpt =
                repository.findByUserIdAndIdempotencyKeyAndEndpoint(userId, key, endpoint);

        if (existingOpt.isEmpty()) {
            IdempotencyKey created = repository.saveAndFlush(
                    new IdempotencyKey(key, userId, endpoint, requestHash, expiresAt));
            return AcquireResult.proceed(created.getId());
        }

        IdempotencyKey existing = existingOpt.get();
        if (existing.getExpiresAt().isBefore(now) || existing.getStatus() == IdempotencyStatus.FAILED) {
            existing.setRequestHash(requestHash);
            existing.setStatus(IdempotencyStatus.IN_PROGRESS);
            existing.setResponseStatus(null);
            existing.setResponseBody(null);
            existing.setTransactionId(null);
            existing.setExpiresAt(expiresAt);
            repository.saveAndFlush(existing);
            return AcquireResult.proceed(existing.getId());
        }

        if (!existing.getRequestHash().equals(requestHash)) {
            throw new ConflictException("IDEMPOTENCY_KEY_REUSED",
                    "Idempotency-Key was already used with a different request payload");
        }

        if (existing.getStatus() == IdempotencyStatus.IN_PROGRESS) {
            throw new ConflictException("IDEMPOTENCY_IN_PROGRESS",
                    "A request with this Idempotency-Key is currently being processed");
        }

        T cachedResponse = fromJson(existing.getResponseBody(), responseType);
        return AcquireResult.replay(cachedResponse);
    }

    private String hashRequest(Object payload) {
        try {
            byte[] json = objectMapper.writeValueAsBytes(payload);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(json));
        } catch (JsonProcessingException | NoSuchAlgorithmException e) {
            throw new IllegalStateException("Failed to compute request hash", e);
        }
    }

    private String toJson(Object payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize idempotency response", e);
        }
    }

    private <T> T fromJson(String json, Class<T> type) {
        try {
            var node = objectMapper.readTree(json);
            if (node.isTextual()) {
                return objectMapper.readValue(node.asText(), type);
            }
            return objectMapper.treeToValue(node, type);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to deserialize cached idempotency response", e);
        }
    }

    public record AcquireResult<T>(Long recordId, T cachedResponse, boolean replay) {
        public static <T> AcquireResult<T> proceed(Long recordId) {
            return new AcquireResult<>(recordId, null, false);
        }

        public static <T> AcquireResult<T> replay(T cachedResponse) {
            return new AcquireResult<>(null, cachedResponse, true);
        }
    }
}
