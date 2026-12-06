package com.velorax.ledger.dto;

import com.velorax.ledger.entity.LedgerEntry;
import com.velorax.ledger.entity.LedgerEntryType;

import java.math.BigDecimal;
import java.time.Instant;

public record LedgerEntryResponse(
        Long id,
        String ledgerAccountCode,
        String ledgerAccountName,
        LedgerEntryType entryType,
        BigDecimal amount,
        String currency,
        String description,
        Instant createdAt
) {
    public static LedgerEntryResponse from(LedgerEntry entry) {
        return new LedgerEntryResponse(
                entry.getId(),
                entry.getLedgerAccount().getCode(),
                entry.getLedgerAccount().getName(),
                entry.getEntryType(),
                entry.getAmount(),
                entry.getCurrency(),
                entry.getDescription(),
                entry.getCreatedAt()
        );
    }
}
