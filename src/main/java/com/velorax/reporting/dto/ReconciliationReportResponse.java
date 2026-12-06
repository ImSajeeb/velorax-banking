package com.velorax.reporting.dto;

import com.velorax.account.dto.AccountBalanceResponse;

import java.util.List;

public record ReconciliationReportResponse(
        int totalAccounts,
        int reconciledAccounts,
        int discrepantAccounts,
        List<AccountBalanceResponse> accounts
) {
}
