package com.velorax.account.repository;

import com.velorax.account.entity.AccountRequest;
import com.velorax.account.entity.AccountRequestStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface AccountRequestRepository extends JpaRepository<AccountRequest, Long> {

    @Query("""
            SELECT r FROM AccountRequest r
            JOIN FETCH r.customer
            LEFT JOIN FETCH r.createdAccount
            WHERE r.id = :id
            """)
    Optional<AccountRequest> findWithDetailsById(@Param("id") Long id);

    @Query(value = """
            SELECT r FROM AccountRequest r
            JOIN FETCH r.customer c
            LEFT JOIN FETCH r.createdAccount
            WHERE (:status IS NULL OR r.status = :status)
            """,
            countQuery = "SELECT COUNT(r) FROM AccountRequest r WHERE (:status IS NULL OR r.status = :status)")
    Page<AccountRequest> findAllWithDetails(@Param("status") AccountRequestStatus status, Pageable pageable);

    @Query(value = """
            SELECT r FROM AccountRequest r
            JOIN FETCH r.customer c
            LEFT JOIN FETCH r.createdAccount
            WHERE c.id = :customerId
            """,
            countQuery = "SELECT COUNT(r) FROM AccountRequest r WHERE r.customer.id = :customerId")
    Page<AccountRequest> findByCustomerIdWithDetails(@Param("customerId") Long customerId, Pageable pageable);
}
