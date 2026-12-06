package com.velorax.reporting.dto;

import java.math.BigDecimal;
import java.util.List;

public record MonthlySummaryResponse(
        int year,
        int month,
        long totalTransactions,
        BigDecimal totalPostedVolume,
        List<MonthlySummaryItem> items
) {
}
