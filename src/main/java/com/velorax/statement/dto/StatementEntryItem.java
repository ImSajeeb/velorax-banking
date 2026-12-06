package com.velorax.statement.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record StatementEntryItem(
        Instant entryDate,
        String transactionReference,
        String transactionType,
        String description,
        BigDecimal debit,
        BigDecimal credit,
        BigDecimal runningBalance
) {
}
