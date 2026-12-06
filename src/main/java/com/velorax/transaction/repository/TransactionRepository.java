package com.velorax.transaction.repository;

import com.velorax.transaction.entity.Transaction;
import com.velorax.transaction.entity.TransactionStatus;
import com.velorax.transaction.entity.TransactionType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface TransactionRepository extends JpaRepository<Transaction, Long> {

    Optional<Transaction> findByReference(String reference);

    @Query("""
            SELECT t FROM Transaction t
            LEFT JOIN FETCH t.sourceAccount sa
            LEFT JOIN FETCH sa.customer
            LEFT JOIN FETCH t.destinationAccount da
            LEFT JOIN FETCH da.customer
            LEFT JOIN FETCH t.reversedTransaction
            WHERE t.reference = :reference
            """)
    Optional<Transaction> findWithAccountsByReference(@Param("reference") String reference);

    @Query("""
            SELECT COALESCE(SUM(t.amount), 0)
            FROM Transaction t
            WHERE t.sourceAccount.id = :accountId
              AND t.type = com.velorax.transaction.entity.TransactionType.WITHDRAWAL
              AND t.status = com.velorax.transaction.entity.TransactionStatus.POSTED
              AND t.createdAt >= :start
              AND t.createdAt <= :end
            """)
    BigDecimal sumPostedWithdrawalsBetween(
            @Param("accountId") Long accountId,
            @Param("start") Instant start,
            @Param("end") Instant end);

    @Query("""
            SELECT t FROM Transaction t
            LEFT JOIN t.sourceAccount sa
            LEFT JOIN sa.customer sc
            LEFT JOIN t.destinationAccount da
            LEFT JOIN da.customer dc
            WHERE (:accountNumber IS NULL OR sa.accountNumber = :accountNumber OR da.accountNumber = :accountNumber)
              AND (:type IS NULL OR t.type = :type)
              AND (:status IS NULL OR t.status = :status)
              AND (:reference IS NULL OR LOWER(t.reference) LIKE LOWER(CONCAT('%', :reference, '%')))
              AND (:fromDate IS NULL OR t.createdAt >= :fromDate)
              AND (:toDate IS NULL OR t.createdAt <= :toDate)
              AND (:ownerUserId IS NULL OR sc.user.id = :ownerUserId OR dc.user.id = :ownerUserId)
            """)
    Page<Transaction> findHistory(
            @Param("accountNumber") String accountNumber,
            @Param("type") TransactionType type,
            @Param("status") TransactionStatus status,
            @Param("reference") String reference,
            @Param("fromDate") Instant fromDate,
            @Param("toDate") Instant toDate,
            @Param("ownerUserId") Long ownerUserId,
            Pageable pageable);

    @Query("""
            SELECT t.type, t.status, COUNT(t), COALESCE(SUM(t.amount), 0)
            FROM Transaction t
            WHERE t.createdAt >= :start AND t.createdAt < :end
            GROUP BY t.type, t.status
            ORDER BY t.type, t.status
            """)
    List<Object[]> findMonthlySummaryRows(@Param("start") Instant start, @Param("end") Instant end);

    @Query("""
            SELECT t.status, COUNT(t), COALESCE(SUM(t.amount), 0)
            FROM Transaction t
            GROUP BY t.status
            ORDER BY t.status
            """)
    List<Object[]> findStatusSummaryRows();

    @Query("""
            SELECT t FROM Transaction t
            WHERE t.createdAt >= :start AND t.createdAt <= :end
            ORDER BY t.createdAt ASC
            """)
    List<Transaction> findAllBetween(@Param("start") Instant start, @Param("end") Instant end);
}
