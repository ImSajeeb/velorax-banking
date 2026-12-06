package com.velorax.account.repository;

import com.velorax.account.entity.Account;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface AccountRepository extends JpaRepository<Account, Long> {

    @Query("SELECT a.id FROM Account a WHERE a.accountNumber = :accountNumber")
    Optional<Long> findIdByAccountNumber(@Param("accountNumber") String accountNumber);

    @Query("""
            SELECT a FROM Account a
            JOIN FETCH a.customer c
            JOIN FETCH a.accountType
            JOIN FETCH a.ledgerAccount
            WHERE a.id = :id
            """)
    Optional<Account> findWithDetailsById(@Param("id") Long id);

    @Query("""
            SELECT a FROM Account a
            JOIN FETCH a.customer c
            JOIN FETCH a.accountType
            JOIN FETCH a.ledgerAccount
            WHERE a.accountNumber = :accountNumber
            """)
    Optional<Account> findByAccountNumber(@Param("accountNumber") String accountNumber);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Account a JOIN FETCH a.customer JOIN FETCH a.accountType JOIN FETCH a.ledgerAccount WHERE a.id = :id")
    Optional<Account> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Account a JOIN FETCH a.customer JOIN FETCH a.accountType JOIN FETCH a.ledgerAccount WHERE a.accountNumber = :accountNumber")
    Optional<Account> findByAccountNumberForUpdate(@Param("accountNumber") String accountNumber);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Account a JOIN FETCH a.customer JOIN FETCH a.accountType JOIN FETCH a.ledgerAccount WHERE a.id IN :ids ORDER BY a.id ASC")
    List<Account> findAllByIdInOrderByIdAscForUpdate(@Param("ids") List<Long> ids);

    Page<Account> findByDeletedAtIsNull(Pageable pageable);

    Page<Account> findByDeletedAtIsNotNull(Pageable pageable);

    Page<Account> findByCustomerIdAndDeletedAtIsNull(Long customerId, Pageable pageable);

    List<Account> findByCustomerIdAndDeletedAtIsNullOrderByIdAsc(Long customerId);

    List<Account> findByCustomerIdOrderByIdAsc(Long customerId);

    boolean existsByAccountNumber(String accountNumber);
}
