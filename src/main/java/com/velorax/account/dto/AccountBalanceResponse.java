package com.velorax.account.dto;

import com.velorax.account.entity.AccountStatus;

import java.math.BigDecimal;

/**
 * Balance snapshot comparing the stored account balance with the ledger-reconstructed balance.
 */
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
