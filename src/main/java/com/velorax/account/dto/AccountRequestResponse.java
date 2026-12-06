package com.velorax.account.dto;

import com.velorax.account.entity.AccountRequest;
import com.velorax.account.entity.AccountRequestStatus;

import java.time.Instant;

public record AccountRequestResponse(
        Long id,
        Long customerId,
        String customerCode,
        String customerName,
        String accountTypeCode,
        String currency,
        String note,
        AccountRequestStatus status,
        String reviewNote,
        Long createdAccountId,
        String createdAccountNumber,
        Instant reviewedAt,
        Instant createdAt
) {
    public static AccountRequestResponse from(AccountRequest r) {
        String fullName = r.getCustomer().getFirstName() + " " + r.getCustomer().getLastName();
        return new AccountRequestResponse(
                r.getId(),
                r.getCustomer().getId(),
                r.getCustomer().getCustomerCode(),
                fullName,
                r.getAccountTypeCode(),
                r.getCurrency(),
                r.getNote(),
                r.getStatus(),
                r.getReviewNote(),
                r.getCreatedAccount() != null ? r.getCreatedAccount().getId() : null,
                r.getCreatedAccount() != null ? r.getCreatedAccount().getAccountNumber() : null,
                r.getReviewedAt(),
                r.getCreatedAt()
        );
    }
}
