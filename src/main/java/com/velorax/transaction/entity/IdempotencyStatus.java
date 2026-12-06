package com.velorax.transaction.entity;

/**
 * Processing state for an idempotent API request.
 */
public enum IdempotencyStatus {
    IN_PROGRESS,
    COMPLETED,
    FAILED
}
