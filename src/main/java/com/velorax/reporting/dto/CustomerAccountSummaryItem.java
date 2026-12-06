package com.velorax.reporting.dto;

import com.velorax.account.entity.AccountStatus;

import java.math.BigDecimal;
import java.time.Instant;

public record CustomerAccountSummaryItem(
        Long accountId,
        String accountNumber,
        String accountTypeCode,
        String accountTypeName,
        String currency,
        AccountStatus status,
        BigDecimal storedBalance,
        BigDecimal ledgerBalance,
        BigDecimal discrepancy,
        Instant openedAt
) {
}
