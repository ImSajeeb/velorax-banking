package com.velorax.transaction.service;

import com.velorax.account.entity.Account;
import com.velorax.account.entity.AccountStatus;
import com.velorax.account.repository.AccountRepository;
import com.velorax.audit.service.AuditService;
import com.velorax.common.exception.BusinessException;
import com.velorax.common.exception.ResourceNotFoundException;
import com.velorax.common.exception.UnauthorizedAccessException;
import com.velorax.common.response.PagedResponse;
import com.velorax.customer.entity.CustomerStatus;
import com.velorax.ledger.dto.LedgerPostingLine;
import com.velorax.ledger.entity.LedgerAccount;
import com.velorax.ledger.entity.LedgerEntryType;
import com.velorax.ledger.service.LedgerService;
import com.velorax.security.SecurityUtils;
import com.velorax.security.entity.User;
import com.velorax.security.repository.UserRepository;
import com.velorax.transaction.dto.DepositRequest;
import com.velorax.transaction.dto.ReversalRequest;
import com.velorax.transaction.dto.TransactionResponse;
import com.velorax.transaction.dto.TransferRequest;
import com.velorax.transaction.dto.WithdrawalRequest;
import com.velorax.transaction.entity.Transaction;
import com.velorax.transaction.entity.TransactionStatus;
import com.velorax.transaction.entity.TransactionType;
import com.velorax.transaction.repository.TransactionRepository;
import com.velorax.transaction.service.IdempotencyService.AcquireResult;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Executes atomic, locked, idempotent, double-entry financial operations.
 */
@Service
public class TransactionService {

    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;
    private final UserRepository userRepository;
    private final LedgerService ledgerService;
    private final IdempotencyService idempotencyService;
    private final AuditService auditService;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;

    public TransactionService(
            AccountRepository accountRepository,
            TransactionRepository transactionRepository,
            UserRepository userRepository,
            LedgerService ledgerService,
            IdempotencyService idempotencyService,
            AuditService auditService,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
        this.userRepository = userRepository;
        this.ledgerService = ledgerService;
        this.idempotencyService = idempotencyService;
        this.auditService = auditService;
        this.clock = clock;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public TransactionResponse deposit(String idempotencyKey, DepositRequest request) {
        Long currentUserId = SecurityUtils.currentUserId();
        return executeIdempotently(
                currentUserId,
                idempotencyKey,
                "/api/v1/transactions/deposit",
                request,
                () -> performDeposit(currentUserId, request)
        );
    }

    public TransactionResponse withdraw(String idempotencyKey, WithdrawalRequest request) {
        Long currentUserId = SecurityUtils.currentUserId();
        return executeIdempotently(
                currentUserId,
                idempotencyKey,
                "/api/v1/transactions/withdrawal",
                request,
                () -> performWithdrawal(currentUserId, request)
        );
    }

    public TransactionResponse transfer(String idempotencyKey, TransferRequest request) {
        Long currentUserId = SecurityUtils.currentUserId();
        return executeIdempotently(
                currentUserId,
                idempotencyKey,
                "/api/v1/transactions/transfer",
                request,
                () -> performTransfer(currentUserId, request)
        );
    }

    @Transactional
    public TransactionResponse reverse(String reference, ReversalRequest request) {
        Transaction original = transactionRepository.findByReference(reference)
                .orElseThrow(() -> new ResourceNotFoundException("Transaction not found with reference: " + reference));

        if (original.getStatus() != TransactionStatus.POSTED || original.getType() == TransactionType.REVERSAL) {
            throw new BusinessException("TRANSACTION_NOT_REVERSIBLE",
                    "Only POSTED non-reversal transactions can be reversed");
        }

        Account source = original.getSourceAccount();
        Account dest = original.getDestinationAccount();
        List<Long> accountIds = collectDistinctSortedIds(source, dest);
        Map<Long, Account> lockedById = lockAccountsInOrder(accountIds);

        Account lockedSource = source != null ? lockedById.get(source.getId()) : null;
        Account lockedDest = dest != null ? lockedById.get(dest.getId()) : null;
        BigDecimal amount = original.getAmount();

        if (lockedDest != null && lockedDest.getBalance().compareTo(amount) < 0) {
            throw new BusinessException("INSUFFICIENT_FUNDS_FOR_REVERSAL",
                    "Destination account no longer has sufficient funds to reverse this transaction");
        }

        User actor = userRepository.getReferenceById(SecurityUtils.currentUserId());
        Instant now = clock.instant();
        String revRef = generateReference();
        String desc = "Reversal of " + original.getReference() + ": " + request.reason().trim();

        original.setStatus(TransactionStatus.REVERSED);
        transactionRepository.save(original);

        // Swap source and destination to reflect the reverse flow of funds.
        Transaction reversal = transactionRepository.save(new Transaction(
                revRef,
                TransactionType.REVERSAL,
                TransactionStatus.POSTED,
                lockedDest,
                lockedSource,
                amount,
                original.getCurrency(),
                desc,
                original,
                actor,
                now
        ));

        LedgerAccount cashAccount = ledgerService.getCashSettlementAccount();
        List<LedgerPostingLine> reversalLines = buildReversalLines(
                original.getType(), lockedSource, lockedDest, cashAccount, amount, original.getCurrency(), desc);
        ledgerService.postBalancedEntries(reversal, reversalLines);

        if (lockedDest != null) {
            lockedDest.setBalance(lockedDest.getBalance().subtract(amount));
            accountRepository.save(lockedDest);
        }
        if (lockedSource != null) {
            lockedSource.setBalance(lockedSource.getBalance().add(amount));
            accountRepository.save(lockedSource);
        }

        auditService.record(
                SecurityUtils.currentUserId(),
                "TRANSACTION_REVERSED",
                "Transaction",
                original.getReference(),
                Map.of("reversalReference", revRef, "reason", request.reason().trim())
        );

        return TransactionResponse.from(reversal);
    }

    @Transactional(readOnly = true)
    public TransactionResponse getByReference(String reference) {
        Transaction tx = transactionRepository.findWithAccountsByReference(reference)
                .orElseThrow(() -> new ResourceNotFoundException("Transaction not found with reference: " + reference));

        if (!SecurityUtils.isAdmin()) {
            Long currentUserId = SecurityUtils.currentUserId();
            boolean ownsSource = tx.getSourceAccount() != null
                    && currentUserId.equals(tx.getSourceAccount().getCustomer().getUserId());
            boolean ownsDest = tx.getDestinationAccount() != null
                    && currentUserId.equals(tx.getDestinationAccount().getCustomer().getUserId());
            if (!ownsSource && !ownsDest) {
                throw new UnauthorizedAccessException("You are not authorized to view this transaction");
            }
        }

        return TransactionResponse.from(tx);
    }

    @Transactional(readOnly = true)
    public PagedResponse<TransactionResponse> getHistory(
            String accountNumber,
            TransactionType type,
            TransactionStatus status,
            String reference,
            Instant fromDate,
            Instant toDate,
            boolean mineOnly,
            Pageable pageable) {
        Long ownerUserId = (SecurityUtils.isAdmin() && !mineOnly) ? null : SecurityUtils.currentUserId();
        String normalizedAccount = accountNumber != null && !accountNumber.isBlank() ? accountNumber.trim() : null;
        String normalizedRef = reference != null && !reference.isBlank() ? reference.trim() : null;

        Page<TransactionResponse> page = transactionRepository.findHistory(
                normalizedAccount,
                type,
                status,
                normalizedRef,
                fromDate,
                toDate,
                ownerUserId,
                pageable
        ).map(TransactionResponse::from);

        return PagedResponse.from(page);
    }

    private TransactionResponse executeIdempotently(
            Long userId,
            String idempotencyKey,
            String endpoint,
            Object requestPayload,
            Supplier<TransactionResponse> action) {
        AcquireResult<TransactionResponse> acquired = idempotencyService.acquireOrReplay(
                userId, idempotencyKey, endpoint, requestPayload, TransactionResponse.class);
        if (acquired.replay()) {
            return acquired.cachedResponse();
        }

        try {
            return transactionTemplate.execute(status -> {
                TransactionResponse response = action.get();
                idempotencyService.markCompleted(
                        acquired.recordId(), HttpStatus.CREATED.value(), response, response.id());
                return response;
            });
        } catch (RuntimeException ex) {
            idempotencyService.markFailed(acquired.recordId());
            throw ex;
        }
    }

    private TransactionResponse performDeposit(Long actorUserId, DepositRequest request) {
        Account account = accountRepository.findByAccountNumberForUpdate(request.accountNumber().trim())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Account not found: " + request.accountNumber().trim()));

        SecurityUtils.assertAdminOrOwner(account.getCustomer().getUserId());
        assertAccountOperational(account, "destination");
        validateCurrency(request.currency(), account);

        BigDecimal amount = request.amount();
        Instant now = clock.instant();
        String reference = generateReference();
        String description = resolveDescription(request.description(), "Cash deposit to " + account.getAccountNumber());

        User actor = userRepository.getReferenceById(actorUserId);
        Transaction tx = transactionRepository.save(new Transaction(
                reference,
                TransactionType.DEPOSIT,
                TransactionStatus.POSTED,
                null,
                account,
                amount,
                account.getCurrency(),
                description,
                null,
                actor,
                now
        ));

        LedgerAccount cashAccount = ledgerService.getCashSettlementAccount();
        ledgerService.postBalancedEntries(tx, List.of(
                new LedgerPostingLine(cashAccount, LedgerEntryType.DEBIT, amount, account.getCurrency(), description),
                new LedgerPostingLine(account.getLedgerAccount(), LedgerEntryType.CREDIT, amount, account.getCurrency(), description)
        ));

        account.setBalance(account.getBalance().add(amount));
        accountRepository.save(account);

        return TransactionResponse.from(tx);
    }

    private TransactionResponse performWithdrawal(Long actorUserId, WithdrawalRequest request) {
        Account account = accountRepository.findByAccountNumberForUpdate(request.accountNumber().trim())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Account not found: " + request.accountNumber().trim()));

        SecurityUtils.assertAdminOrOwner(account.getCustomer().getUserId());
        assertAccountOperational(account, "source");
        validateCurrency(request.currency(), account);

        BigDecimal amount = request.amount();
        assertSufficientFundsAndLimits(account, amount);

        Instant now = clock.instant();
        String reference = generateReference();
        String description = resolveDescription(request.description(), "Cash withdrawal from " + account.getAccountNumber());

        User actor = userRepository.getReferenceById(actorUserId);
        Transaction tx = transactionRepository.save(new Transaction(
                reference,
                TransactionType.WITHDRAWAL,
                TransactionStatus.POSTED,
                account,
                null,
                amount,
                account.getCurrency(),
                description,
                null,
                actor,
                now
        ));

        LedgerAccount cashAccount = ledgerService.getCashSettlementAccount();
        ledgerService.postBalancedEntries(tx, List.of(
                new LedgerPostingLine(account.getLedgerAccount(), LedgerEntryType.DEBIT, amount, account.getCurrency(), description),
                new LedgerPostingLine(cashAccount, LedgerEntryType.CREDIT, amount, account.getCurrency(), description)
        ));

        account.setBalance(account.getBalance().subtract(amount));
        accountRepository.save(account);

        return TransactionResponse.from(tx);
    }

    private TransactionResponse performTransfer(Long actorUserId, TransferRequest request) {
        String fromNumber = request.fromAccount().trim();
        String toNumber = request.toAccount().trim();

        if (fromNumber.equals(toNumber)) {
            throw new BusinessException("SELF_TRANSFER_NOT_ALLOWED",
                    "Source and destination accounts must be different");
        }

        Long sourceId = accountRepository.findIdByAccountNumber(fromNumber)
                .orElseThrow(() -> new ResourceNotFoundException("Source account not found: " + fromNumber));
        Long destId = accountRepository.findIdByAccountNumber(toNumber)
                .orElseThrow(() -> new ResourceNotFoundException("Destination account not found: " + toNumber));

        // Lock accounts in deterministic ascending ID order before loading entities into the persistence context.
        List<Long> sortedIds = java.util.stream.Stream.of(sourceId, destId)
                .distinct()
                .sorted()
                .toList();
        Map<Long, Account> lockedById = lockAccountsInOrder(sortedIds);

        Account source = lockedById.get(sourceId);
        Account destination = lockedById.get(destId);

        SecurityUtils.assertOwner(
                source.getCustomer().getUserId(),
                "Fund transfers can only be initiated by the source account owner");
        assertAccountOperational(source, "source");
        assertAccountOperational(destination, "destination");

        if (!source.getCurrency().equals(destination.getCurrency())) {
            throw new BusinessException("CURRENCY_MISMATCH",
                    "Cross-currency transfers are not supported between " + source.getCurrency()
                            + " and " + destination.getCurrency());
        }
        validateCurrency(request.currency(), source);

        BigDecimal amount = request.amount();
        assertSufficientBalance(source, amount);

        Instant now = clock.instant();
        String reference = generateReference();
        String description = resolveDescription(
                request.description(),
                "Fund transfer from " + source.getAccountNumber() + " to " + destination.getAccountNumber());

        User actor = userRepository.getReferenceById(actorUserId);
        Transaction tx = transactionRepository.save(new Transaction(
                reference,
                TransactionType.TRANSFER,
                TransactionStatus.POSTED,
                source,
                destination,
                amount,
                source.getCurrency(),
                description,
                null,
                actor,
                now
        ));

        ledgerService.postBalancedEntries(tx, List.of(
                new LedgerPostingLine(source.getLedgerAccount(), LedgerEntryType.DEBIT, amount, source.getCurrency(), description),
                new LedgerPostingLine(destination.getLedgerAccount(), LedgerEntryType.CREDIT, amount, source.getCurrency(), description)
        ));

        source.setBalance(source.getBalance().subtract(amount));
        destination.setBalance(destination.getBalance().add(amount));
        accountRepository.save(source);
        accountRepository.save(destination);

        return TransactionResponse.from(tx);
    }

    private void assertAccountOperational(Account account, String roleLabel) {
        if (account.isDeleted()) {
            throw new BusinessException("ACCOUNT_DELETED",
                    "The " + roleLabel + " account (" + account.getAccountNumber()
                            + ") has been removed and cannot process transactions");
        }
        if (account.getStatus() != AccountStatus.ACTIVE) {
            throw new BusinessException("ACCOUNT_NOT_ACTIVE",
                    "The " + roleLabel + " account (" + account.getAccountNumber()
                            + ") is not active (status: " + account.getStatus() + ")");
        }
        if (account.getCustomer().getStatus() != CustomerStatus.ACTIVE) {
            throw new BusinessException("CUSTOMER_NOT_ACTIVE",
                    "Customer profile for " + roleLabel + " account is not active");
        }
    }

    private void validateCurrency(String requestedCurrency, Account account) {
        if (requestedCurrency != null && !requestedCurrency.isBlank()
                && !account.getCurrency().equalsIgnoreCase(requestedCurrency.trim())) {
            throw new BusinessException("CURRENCY_MISMATCH",
                    "Requested currency " + requestedCurrency + " does not match account currency "
                            + account.getCurrency());
        }
    }

    private void assertSufficientBalance(Account account, BigDecimal amount) {
        if (account.getBalance().compareTo(amount) < 0) {
            throw new BusinessException("INSUFFICIENT_FUNDS",
                    "Insufficient balance in account " + account.getAccountNumber());
        }
        BigDecimal remaining = account.getBalance().subtract(amount);
        BigDecimal minBalance = account.getAccountType().getMinBalance();
        if (remaining.compareTo(minBalance) < 0) {
            throw new BusinessException("MINIMUM_BALANCE_VIOLATION",
                    "Operation would bring balance below minimum required balance of " + minBalance);
        }
    }

    private void assertSufficientFundsAndLimits(Account account, BigDecimal amount) {
        assertSufficientBalance(account, amount);

        BigDecimal dailyLimit = account.getAccountType().getDailyWithdrawalLimit();
        if (dailyLimit != null) {
            LocalDate todayUtc = LocalDate.now(clock.withZone(ZoneOffset.UTC));
            Instant startOfDay = todayUtc.atStartOfDay(ZoneOffset.UTC).toInstant();
            Instant endOfDay = todayUtc.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().minusNanos(1);
            BigDecimal withdrawnToday = transactionRepository.sumPostedWithdrawalsBetween(
                    account.getId(), startOfDay, endOfDay);
            if (withdrawnToday.add(amount).compareTo(dailyLimit) > 0) {
                throw new BusinessException("DAILY_WITHDRAWAL_LIMIT_EXCEEDED",
                        "Daily withdrawal limit of " + dailyLimit + " exceeded for account "
                                + account.getAccountNumber());
            }
        }
    }

    private List<Long> collectDistinctSortedIds(Account first, Account second) {
        return java.util.stream.Stream.of(first, second)
                .filter(java.util.Objects::nonNull)
                .map(Account::getId)
                .distinct()
                .sorted()
                .toList();
    }

    private Map<Long, Account> lockAccountsInOrder(List<Long> sortedIds) {
        if (sortedIds.isEmpty()) {
            return Map.of();
        }
        List<Account> locked = accountRepository.findAllByIdInOrderByIdAscForUpdate(sortedIds);
        if (locked.size() != sortedIds.size()) {
            throw new ResourceNotFoundException("One or more accounts could not be locked");
        }
        return locked.stream().collect(java.util.stream.Collectors.toMap(Account::getId, a -> a));
    }

    private List<LedgerPostingLine> buildReversalLines(
            TransactionType originalType,
            Account lockedSource,
            Account lockedDest,
            LedgerAccount cashAccount,
            BigDecimal amount,
            String currency,
            String description) {
        return switch (originalType) {
            case DEPOSIT -> List.of(
                    new LedgerPostingLine(lockedDest.getLedgerAccount(), LedgerEntryType.DEBIT, amount, currency, description),
                    new LedgerPostingLine(cashAccount, LedgerEntryType.CREDIT, amount, currency, description)
            );
            case WITHDRAWAL -> List.of(
                    new LedgerPostingLine(cashAccount, LedgerEntryType.DEBIT, amount, currency, description),
                    new LedgerPostingLine(lockedSource.getLedgerAccount(), LedgerEntryType.CREDIT, amount, currency, description)
            );
            case TRANSFER -> List.of(
                    new LedgerPostingLine(lockedDest.getLedgerAccount(), LedgerEntryType.DEBIT, amount, currency, description),
                    new LedgerPostingLine(lockedSource.getLedgerAccount(), LedgerEntryType.CREDIT, amount, currency, description)
            );
            case REVERSAL -> throw new BusinessException("TRANSACTION_NOT_REVERSIBLE",
                    "Reversal transactions cannot be reversed");
        };
    }

    private String resolveDescription(String supplied, String fallback) {
        return supplied != null && !supplied.isBlank() ? supplied.trim() : fallback;
    }

    private String generateReference() {
        return "TXN-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase();
    }
}
