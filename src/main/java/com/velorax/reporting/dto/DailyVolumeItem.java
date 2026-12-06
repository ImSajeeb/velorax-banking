package com.velorax.reporting.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record DailyVolumeItem(
        LocalDate date,
        long transactionCount,
        BigDecimal totalAmount
) {
}
