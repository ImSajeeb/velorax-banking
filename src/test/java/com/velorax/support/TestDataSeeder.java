package com.velorax.support;

import com.velorax.account.entity.AccountType;
import com.velorax.account.repository.AccountTypeRepository;
import com.velorax.customer.entity.Customer;
import com.velorax.customer.entity.CustomerStatus;
import com.velorax.customer.repository.CustomerRepository;
import com.velorax.ledger.entity.AccountCategory;
import com.velorax.ledger.entity.LedgerAccount;
import com.velorax.ledger.entity.NormalBalance;
import com.velorax.ledger.repository.LedgerAccountRepository;
import com.velorax.ledger.service.LedgerService;
import com.velorax.security.CustomUserDetails;
import com.velorax.security.JwtService;
import com.velorax.security.entity.Role;
import com.velorax.security.entity.User;
import com.velorax.security.repository.RoleRepository;
import com.velorax.security.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

/**
 * Seeds baseline roles, account types, system ledger accounts, and test admin credentials for H2 integration tests.
 */
@Component
public class TestDataSeeder {

    private final RoleRepository roleRepository;
    private final AccountTypeRepository accountTypeRepository;
    private final LedgerAccountRepository ledgerAccountRepository;
    private final UserRepository userRepository;
    private final CustomerRepository customerRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public TestDataSeeder(
            RoleRepository roleRepository,
            AccountTypeRepository accountTypeRepository,
            LedgerAccountRepository ledgerAccountRepository,
            UserRepository userRepository,
            CustomerRepository customerRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService) {
        this.roleRepository = roleRepository;
        this.accountTypeRepository = accountTypeRepository;
        this.ledgerAccountRepository = ledgerAccountRepository;
        this.userRepository = userRepository;
        this.customerRepository = customerRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @Transactional
    public void seedReferenceData() {
        if (roleRepository.findByName("ROLE_ADMIN").isEmpty()) {
            roleRepository.save(new Role("ROLE_ADMIN"));
        }
        if (roleRepository.findByName("ROLE_CUSTOMER").isEmpty()) {
            roleRepository.save(new Role("ROLE_CUSTOMER"));
        }
        if (accountTypeRepository.findByCode("SAVINGS").isEmpty()) {
            accountTypeRepository.save(new AccountType(
                    "SAVINGS", "Savings Account", new BigDecimal("500.0000"), new BigDecimal("100000.0000"), true));
        }
        if (accountTypeRepository.findByCode("CURRENT").isEmpty()) {
            accountTypeRepository.save(new AccountType(
                    "CURRENT", "Current Account", BigDecimal.ZERO, new BigDecimal("500000.0000"), true));
        }
        if (ledgerAccountRepository.findByCode(LedgerService.CASH_SETTLEMENT_CODE).isEmpty()) {
            ledgerAccountRepository.save(new LedgerAccount(
                    LedgerService.CASH_SETTLEMENT_CODE,
                    "Cash and Settlement Vault",
                    AccountCategory.ASSET,
                    NormalBalance.DEBIT,
                    true,
                    "BDT"
            ));
        }
    }

    @Transactional
    public String ensureAdminToken(String username) {
        seedReferenceData();
        User admin = userRepository.findByUsername(username).orElseGet(() -> {
            Role adminRole = roleRepository.findByName("ROLE_ADMIN").orElseThrow();
            User u = new User(username, username + "@velorax.local", passwordEncoder.encode("AdminPass123!"));
            u.addRole(adminRole);
            return userRepository.save(u);
        });
        return jwtService.generateToken(new CustomUserDetails(admin));
    }

    @Transactional
    public long approveCustomerByUserId(Long userId) {
        Customer customer = customerRepository.findByUserId(userId).orElseThrow();
        customer.setStatus(CustomerStatus.ACTIVE);
        return customerRepository.save(customer).getId();
    }
}
