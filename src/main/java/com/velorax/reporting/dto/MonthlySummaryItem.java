package com.velorax.reporting.dto;

import com.velorax.transaction.entity.TransactionStatus;
import com.velorax.transaction.entity.TransactionType;

import java.math.BigDecimal;

public record MonthlySummaryItem(
        TransactionType transactionType,
        TransactionStatus transactionStatus,
        long transactionCount,
        BigDecimal totalAmount
) {
}
