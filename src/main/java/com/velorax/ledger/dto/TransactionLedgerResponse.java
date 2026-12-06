package com.velorax.ledger.dto;

import java.math.BigDecimal;
import java.util.List;

public record TransactionLedgerResponse(
        String transactionReference,
        List<LedgerEntryResponse> entries,
        BigDecimal totalDebit,
        BigDecimal totalCredit,
        boolean balanced
) {
}
