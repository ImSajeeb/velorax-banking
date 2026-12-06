package com.velorax.ledger.repository;

import com.velorax.ledger.entity.LedgerEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, Long> {

    @Query("""
            SELECT le FROM LedgerEntry le
            JOIN FETCH le.ledgerAccount
            JOIN FETCH le.transaction
            WHERE le.transaction.reference = :reference
            ORDER BY le.id ASC
            """)
    List<LedgerEntry> findByTransactionReferenceOrderByIdAsc(@Param("reference") String reference);

    @Query("""
            SELECT COALESCE(SUM(CASE WHEN le.entryType = com.velorax.ledger.entity.LedgerEntryType.CREDIT THEN le.amount ELSE 0 END), 0)
                 - COALESCE(SUM(CASE WHEN le.entryType = com.velorax.ledger.entity.LedgerEntryType.DEBIT THEN le.amount ELSE 0 END), 0)
            FROM LedgerEntry le
            WHERE le.ledgerAccount.id = :ledgerAccountId
              AND le.transaction.status IN (
                  com.velorax.transaction.entity.TransactionStatus.POSTED,
                  com.velorax.transaction.entity.TransactionStatus.REVERSED
              )
            """)
    BigDecimal calculateLiabilityBalance(@Param("ledgerAccountId") Long ledgerAccountId);

    @Query("""
            SELECT COALESCE(SUM(CASE WHEN le.entryType = com.velorax.ledger.entity.LedgerEntryType.CREDIT THEN le.amount ELSE 0 END), 0)
                 - COALESCE(SUM(CASE WHEN le.entryType = com.velorax.ledger.entity.LedgerEntryType.DEBIT THEN le.amount ELSE 0 END), 0)
            FROM LedgerEntry le
            WHERE le.ledgerAccount.id = :ledgerAccountId
              AND le.transaction.status IN (
                  com.velorax.transaction.entity.TransactionStatus.POSTED,
                  com.velorax.transaction.entity.TransactionStatus.REVERSED
              )
              AND le.createdAt < :start
            """)
    BigDecimal calculateOpeningBalanceBefore(
            @Param("ledgerAccountId") Long ledgerAccountId,
            @Param("start") Instant start);

    @Query("""
            SELECT le FROM LedgerEntry le
            JOIN FETCH le.transaction t
            WHERE le.ledgerAccount.id = :ledgerAccountId
              AND t.status IN (
                  com.velorax.transaction.entity.TransactionStatus.POSTED,
                  com.velorax.transaction.entity.TransactionStatus.REVERSED
              )
              AND le.createdAt >= :start
              AND le.createdAt <= :end
            ORDER BY le.createdAt ASC, le.id ASC
            """)
    List<LedgerEntry> findStatementEntriesBetween(
            @Param("ledgerAccountId") Long ledgerAccountId,
            @Param("start") Instant start,
            @Param("end") Instant end);
}
