package com.velorax.ledger.dto;

import com.velorax.ledger.entity.LedgerAccount;
import com.velorax.ledger.entity.LedgerEntryType;

import java.math.BigDecimal;

/**
 * Internal value object representing one debit or credit posting line.
 */
public record LedgerPostingLine(
        LedgerAccount ledgerAccount,
        LedgerEntryType entryType,
        BigDecimal amount,
        String currency,
        String description
) {
}
