package com.velorax.transaction.dto;

import com.velorax.transaction.entity.Transaction;
import com.velorax.transaction.entity.TransactionStatus;
import com.velorax.transaction.entity.TransactionType;

import java.math.BigDecimal;
import java.time.Instant;

public record TransactionResponse(
        Long id,
        String reference,
        TransactionType type,
        TransactionStatus status,
        String sourceAccountNumber,
        String destinationAccountNumber,
        BigDecimal amount,
        String currency,
        String description,
        String reversedTransactionReference,
        Instant postedAt,
        Instant createdAt
) {
    public static TransactionResponse from(Transaction tx) {
        return new TransactionResponse(
                tx.getId(),
                tx.getReference(),
                tx.getType(),
                tx.getStatus(),
                tx.getSourceAccount() != null ? tx.getSourceAccount().getAccountNumber() : null,
                tx.getDestinationAccount() != null ? tx.getDestinationAccount().getAccountNumber() : null,
                tx.getAmount(),
                tx.getCurrency(),
                tx.getDescription(),
                tx.getReversedTransaction() != null ? tx.getReversedTransaction().getReference() : null,
                tx.getPostedAt(),
                tx.getCreatedAt()
        );
    }
}
