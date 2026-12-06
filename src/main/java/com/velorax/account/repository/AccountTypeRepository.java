package com.velorax.account.repository;

import com.velorax.account.entity.AccountType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AccountTypeRepository extends JpaRepository<AccountType, Long> {

    Optional<AccountType> findByCode(String code);

    List<AccountType> findByActiveTrue();
}
