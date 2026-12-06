package com.velorax.statement.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record AccountStatementResponse(
        Long accountId,
        String accountNumber,
        String customerName,
        String accountType,
        String currency,
        Instant periodStart,
        Instant periodEnd,
        BigDecimal openingBalance,
        BigDecimal closingBalance,
        BigDecimal totalDebit,
        BigDecimal totalCredit,
        List<StatementEntryItem> entries
) {
}
