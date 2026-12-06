package com.velorax.account.dto;

import com.velorax.account.entity.AccountStatus;

import java.math.BigDecimal;

public record AccountBalanceResponse(
        Long accountId,
        String accountNumber,
        String currency,
        AccountStatus status,
        BigDecimal storedBalance,
        BigDecimal ledgerBalance,
        BigDecimal discrepancy,
        boolean reconciled
) {
}
