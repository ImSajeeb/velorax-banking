package com.velorax.account.dto;

import com.velorax.account.entity.Account;
import com.velorax.account.entity.AccountStatus;

import java.math.BigDecimal;
import java.time.Instant;

public record AccountResponse(
        Long id,
        String accountNumber,
        Long customerId,
        String customerCode,
        String customerName,
        String accountTypeCode,
        String accountTypeName,
        String ledgerAccountCode,
        String currency,
        BigDecimal balance,
        AccountStatus status,
        Instant openedAt,
        Instant closedAt,
        boolean deleted,
        Instant deletedAt,
        Long deletedByUserId,
        String deletionReason
) {
    public static AccountResponse from(Account a) {
        String fullName = a.getCustomer().getFirstName() + " " + a.getCustomer().getLastName();
        return new AccountResponse(
                a.getId(),
                a.getAccountNumber(),
                a.getCustomer().getId(),
                a.getCustomer().getCustomerCode(),
                fullName,
                a.getAccountType().getCode(),
                a.getAccountType().getName(),
                a.getLedgerAccount().getCode(),
                a.getCurrency(),
                a.getBalance(),
                a.getStatus(),
                a.getOpenedAt(),
                a.getClosedAt(),
                a.isDeleted(),
                a.getDeletedAt(),
                a.getDeletedByUserId(),
                a.getDeletionReason()
        );
    }
}
