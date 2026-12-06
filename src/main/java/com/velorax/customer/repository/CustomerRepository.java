package com.velorax.customer.repository;

import com.velorax.customer.entity.Customer;
import com.velorax.customer.entity.CustomerStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface CustomerRepository extends JpaRepository<Customer, Long> {

    boolean existsByEmail(String email);

    boolean existsByEmailAndIdNot(String email, Long id);

    boolean existsByPhone(String phone);

    boolean existsByPhoneAndIdNot(String phone, Long id);

    boolean existsByNationalId(String nationalId);

    @Query("SELECT c FROM Customer c WHERE c.user.id = :userId")
    Optional<Customer> findByUserId(@Param("userId") Long userId);

    @Query("""
            SELECT c FROM Customer c
            WHERE (:status IS NULL OR c.status = :status)
              AND (:query IS NULL OR :query = ''
                   OR LOWER(c.firstName) LIKE LOWER(CONCAT('%', :query, '%'))
                   OR LOWER(c.lastName) LIKE LOWER(CONCAT('%', :query, '%'))
                   OR LOWER(c.email) LIKE LOWER(CONCAT('%', :query, '%'))
                   OR LOWER(c.customerCode) LIKE LOWER(CONCAT('%', :query, '%')))
            """)
    Page<Customer> searchCustomers(
            @Param("query") String query,
            @Param("status") CustomerStatus status,
            Pageable pageable);
}
