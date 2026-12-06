package com.velorax.account.service;

import com.velorax.account.dto.AccountBalanceResponse;
import com.velorax.account.dto.AccountResponse;
import com.velorax.account.dto.CreateAccountRequest;
import com.velorax.account.dto.DeleteAccountRequest;
import com.velorax.account.dto.UpdateAccountStatusRequest;
import com.velorax.account.entity.Account;
import com.velorax.account.entity.AccountStatus;
import com.velorax.account.entity.AccountType;
import com.velorax.account.repository.AccountRepository;
import com.velorax.account.repository.AccountTypeRepository;
import com.velorax.audit.service.AuditService;
import com.velorax.common.exception.BusinessException;
import com.velorax.common.exception.ResourceNotFoundException;
import com.velorax.common.exception.UnauthorizedAccessException;
import com.velorax.common.response.PagedResponse;
import com.velorax.customer.entity.Customer;
import com.velorax.customer.entity.CustomerStatus;
import com.velorax.customer.repository.CustomerRepository;
import com.velorax.ledger.entity.LedgerAccount;
import com.velorax.ledger.service.LedgerService;
import com.velorax.security.SecurityUtils;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.Map;

/**
 * Manages bank account creation, balance reconciliation, and status lifecycle.
 */
@Service
public class AccountService {

    private static final String DEFAULT_CURRENCY = "BDT";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final AccountRepository accountRepository;
    private final AccountTypeRepository accountTypeRepository;
    private final CustomerRepository customerRepository;
    private final LedgerService ledgerService;
    private final AuditService auditService;
    private final Clock clock;

    public AccountService(
            AccountRepository accountRepository,
            AccountTypeRepository accountTypeRepository,
            CustomerRepository customerRepository,
            LedgerService ledgerService,
            AuditService auditService,
            Clock clock) {
        this.accountRepository = accountRepository;
        this.accountTypeRepository = accountTypeRepository;
        this.customerRepository = customerRepository;
        this.ledgerService = ledgerService;
        this.auditService = auditService;
        this.clock = clock;
    }

    @Transactional
    public AccountResponse openAccount(CreateAccountRequest request) {
        Customer customer = resolveCustomerForAccountCreation(request.customerId());
        SecurityUtils.assertAdminOrOwner(customer.getUserId());

        if (customer.getStatus() != CustomerStatus.ACTIVE) {
            String msg = customer.getStatus() == CustomerStatus.INACTIVE
                    ? "Your profile is waiting for admin approval. An admin must approve your profile before you can open a bank account."
                    : "Cannot open an account while customer profile status is " + customer.getStatus();
            throw new BusinessException("CUSTOMER_NOT_ACTIVE", msg);
        }

        String typeCode = request.accountTypeCode().trim().toUpperCase();
        AccountType accountType = accountTypeRepository.findByCode(typeCode)
                .orElseThrow(() -> new ResourceNotFoundException("Account type not found: " + typeCode));
        if (!accountType.isActive()) {
            throw new BusinessException("ACCOUNT_TYPE_INACTIVE",
                    "Account type is currently inactive: " + typeCode);
        }

        String currency = request.currency() != null && !request.currency().isBlank()
                ? request.currency().trim().toUpperCase()
                : DEFAULT_CURRENCY;

        String accountNumber = generateUniqueAccountNumber();
        String customerName = customer.getFirstName() + " " + customer.getLastName();
        LedgerAccount ledgerAccount = ledgerService.createCustomerLiabilityLedgerAccount(
                accountNumber, customerName, currency);

        Account account = new Account(accountNumber, customer, accountType, ledgerAccount, currency);
        Account saved = accountRepository.save(account);

        auditService.record(
                SecurityUtils.currentUserId(),
                "ACCOUNT_OPENED",
                "Account",
                String.valueOf(saved.getId()),
                Map.of(
                        "accountNumber", saved.getAccountNumber(),
                        "customerId", customer.getId(),
                        "accountType", accountType.getCode(),
                        "currency", currency
                )
        );

        return AccountResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public AccountResponse getAccount(Long id) {
        Account account = findWithDetailsById(id);
        SecurityUtils.assertAdminOrOwner(account.getCustomer().getUserId());
        if (!SecurityUtils.isAdmin() && account.isDeleted()) {
            throw new ResourceNotFoundException("Account not found with id: " + id);
        }
        return AccountResponse.from(account);
    }

    @Transactional(readOnly = true)
    public PagedResponse<AccountResponse> listAccounts(Long customerId, boolean mineOnly, Pageable pageable) {
        Page<Account> page;
        if (SecurityUtils.isAdmin() && !mineOnly) {
            page = customerId != null
                    ? accountRepository.findByCustomerIdAndDeletedAtIsNull(customerId, pageable)
                    : accountRepository.findByDeletedAtIsNull(pageable);
        } else {
            Customer ownCustomer = customerRepository.findByUserId(SecurityUtils.currentUserId())
                    .orElse(null);
            if (ownCustomer == null) {
                return PagedResponse.from(Page.empty(pageable));
            }
            if (customerId != null && !customerId.equals(ownCustomer.getId())) {
                throw new UnauthorizedAccessException("You are not authorized to view another customer's accounts");
            }
            page = accountRepository.findByCustomerIdAndDeletedAtIsNull(ownCustomer.getId(), pageable);
        }
        return PagedResponse.from(page.map(AccountResponse::from));
    }

    @Transactional(readOnly = true)
    public PagedResponse<AccountResponse> listDeletedAccounts(Pageable pageable) {
        return PagedResponse.from(accountRepository.findByDeletedAtIsNotNull(pageable).map(AccountResponse::from));
    }

    @Transactional(readOnly = true)
    public AccountBalanceResponse getBalance(Long id) {
        Account account = findWithDetailsById(id);
        SecurityUtils.assertAdminOrOwner(account.getCustomer().getUserId());
        if (!SecurityUtils.isAdmin() && account.isDeleted()) {
            throw new ResourceNotFoundException("Account not found with id: " + id);
        }

        BigDecimal stored = account.getBalance();
        BigDecimal ledger = ledgerService.calculateLedgerBalance(account.getLedgerAccount().getId());
        BigDecimal discrepancy = stored.subtract(ledger);

        return new AccountBalanceResponse(
                account.getId(),
                account.getAccountNumber(),
                account.getCurrency(),
                account.getStatus(),
                stored,
                ledger,
                discrepancy,
                discrepancy.compareTo(BigDecimal.ZERO) == 0
        );
    }

    @Transactional
    public AccountResponse updateStatus(Long id, UpdateAccountStatusRequest request) {
        Account account = findWithDetailsById(id);
        if (account.isDeleted()) {
            throw new BusinessException("ACCOUNT_DELETED",
                    "Deleted account must be recovered before updating its status");
        }
        AccountStatus previous = account.getStatus();
        AccountStatus next = request.status();

        if (previous == AccountStatus.CLOSED && next != AccountStatus.CLOSED) {
            throw new BusinessException("ACCOUNT_ALREADY_CLOSED",
                    "A closed account cannot be reopened or modified");
        }
        if (next == AccountStatus.CLOSED && account.getBalance().compareTo(BigDecimal.ZERO) != 0) {
            throw new BusinessException("NON_ZERO_BALANCE_CLOSE",
                    "Account balance must be zero before closing the account");
        }

        account.setStatus(next);
        if (next == AccountStatus.CLOSED && account.getClosedAt() == null) {
            account.setClosedAt(clock.instant());
        }

        Account saved = accountRepository.save(account);

        auditService.record(
                SecurityUtils.currentUserId(),
                "ACCOUNT_STATUS_UPDATED",
                "Account",
                String.valueOf(saved.getId()),
                Map.of(
                        "accountNumber", saved.getAccountNumber(),
                        "previousStatus", previous.name(),
                        "newStatus", next.name()
                )
        );

        return AccountResponse.from(saved);
    }

    @Transactional
    public AccountResponse softDeleteAccount(Long id, DeleteAccountRequest request) {
        Account account = accountRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found with id: " + id));

        if (account.isDeleted()) {
            throw new BusinessException("ACCOUNT_ALREADY_DELETED", "Account is already deleted");
        }

        String reason = request != null && request.reason() != null && !request.reason().isBlank()
                ? request.reason().trim()
                : "Archived by administrator";

        Long actorUserId = SecurityUtils.currentUserId();
        account.setDeletedAt(clock.instant());
        account.setDeletedByUserId(actorUserId);
        account.setDeletionReason(reason);

        Account saved = accountRepository.save(account);

        auditService.record(
                actorUserId,
                "ACCOUNT_SOFT_DELETED",
                "Account",
                String.valueOf(saved.getId()),
                Map.of(
                        "accountNumber", saved.getAccountNumber(),
                        "customerId", saved.getCustomer().getId(),
                        "preservedBalance", saved.getBalance(),
                        "reason", reason
                )
        );

        return AccountResponse.from(saved);
    }

    @Transactional
    public AccountResponse recoverAccount(Long id) {
        Account account = accountRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found with id: " + id));

        if (!account.isDeleted()) {
            throw new BusinessException("ACCOUNT_NOT_DELETED", "Account is not deleted and does not require recovery");
        }

        Long actorUserId = SecurityUtils.currentUserId();
        String previousReason = account.getDeletionReason() != null ? account.getDeletionReason() : "";
        account.setDeletedAt(null);
        account.setDeletedByUserId(null);
        account.setDeletionReason(null);

        Account saved = accountRepository.save(account);

        auditService.record(
                actorUserId,
                "ACCOUNT_RECOVERED",
                "Account",
                String.valueOf(saved.getId()),
                Map.of(
                        "accountNumber", saved.getAccountNumber(),
                        "customerId", saved.getCustomer().getId(),
                        "previousDeletionReason", previousReason
                )
        );

        return AccountResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public Account findWithDetailsById(Long id) {
        return accountRepository.findWithDetailsById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found with id: " + id));
    }

    private Customer resolveCustomerForAccountCreation(Long requestedCustomerId) {
        if (requestedCustomerId != null) {
            return customerRepository.findById(requestedCustomerId)
                    .orElseThrow(() -> new ResourceNotFoundException("Customer not found with id: " + requestedCustomerId));
        }
        Long currentUserId = SecurityUtils.currentUserId();
        return customerRepository.findByUserId(currentUserId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Customer ID is required when no customer profile is linked to the current user"));
    }

    private String generateUniqueAccountNumber() {
        for (int attempt = 0; attempt < 20; attempt++) {
            int suffix = RANDOM.nextInt(100_000_000);
            String candidate = String.format("10%08d", suffix);
            if (!accountRepository.existsByAccountNumber(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("Unable to generate a unique account number");
    }
}
