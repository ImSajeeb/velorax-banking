package com.velorax.reporting.dto;

import com.velorax.transaction.entity.TransactionStatus;

import java.math.BigDecimal;

public record StatusSummaryItem(
        TransactionStatus status,
        long transactionCount,
        BigDecimal totalAmount
) {
}
