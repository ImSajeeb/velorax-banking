package com.velorax.transaction.entity;

/**
 * Execution lifecycle states for a financial transaction.
 */
public enum TransactionStatus {
    PENDING,
    POSTED,
    FAILED,
    REVERSED
}
