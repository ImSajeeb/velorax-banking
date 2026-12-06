package com.velorax.ledger.service;

import com.velorax.common.exception.BusinessException;
import com.velorax.common.exception.ResourceNotFoundException;
import com.velorax.ledger.dto.LedgerEntryResponse;
import com.velorax.ledger.dto.LedgerPostingLine;
import com.velorax.ledger.dto.TransactionLedgerResponse;
import com.velorax.ledger.entity.AccountCategory;
import com.velorax.ledger.entity.LedgerAccount;
import com.velorax.ledger.entity.LedgerEntry;
import com.velorax.ledger.entity.LedgerEntryType;
import com.velorax.ledger.entity.NormalBalance;
import com.velorax.ledger.repository.LedgerAccountRepository;
import com.velorax.ledger.repository.LedgerEntryRepository;
import com.velorax.security.SecurityUtils;
import com.velorax.transaction.entity.Transaction;
import com.velorax.transaction.repository.TransactionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

/**
 * Enforces double-entry bookkeeping invariants and provides ledger queries.
 */
@Service
public class LedgerService {

    public static final String CASH_SETTLEMENT_CODE = "1000-CASH-SETTLEMENT";

    private final LedgerAccountRepository ledgerAccountRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final TransactionRepository transactionRepository;

    public LedgerService(
            LedgerAccountRepository ledgerAccountRepository,
            LedgerEntryRepository ledgerEntryRepository,
            TransactionRepository transactionRepository) {
        this.ledgerAccountRepository = ledgerAccountRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.transactionRepository = transactionRepository;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public LedgerAccount createCustomerLiabilityLedgerAccount(
            String accountNumber,
            String customerName,
            String currency) {
        String code = "2000-CUST-" + accountNumber;
        String name = "Customer Deposit Liability - " + customerName + " (" + accountNumber + ")";
        LedgerAccount ledgerAccount = new LedgerAccount(
                code,
                name.length() > 120 ? name.substring(0, 120) : name,
                AccountCategory.LIABILITY,
                NormalBalance.CREDIT,
                false,
                currency
        );
        return ledgerAccountRepository.save(ledgerAccount);
    }

    @Transactional(readOnly = true)
    public LedgerAccount getCashSettlementAccount() {
        return ledgerAccountRepository.findByCode(CASH_SETTLEMENT_CODE)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "System cash settlement ledger account is not configured: " + CASH_SETTLEMENT_CODE));
    }

    /**
     * Persists a balanced set of debit and credit ledger entries within an active transaction.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<LedgerEntry> postBalancedEntries(Transaction transaction, List<LedgerPostingLine> lines) {
        if (lines == null || lines.size() < 2) {
            throw new BusinessException("INVALID_LEDGER_POSTING",
                    "A double-entry posting requires at least two ledger lines");
        }

        BigDecimal totalDebit = BigDecimal.ZERO;
        BigDecimal totalCredit = BigDecimal.ZERO;

        for (LedgerPostingLine line : lines) {
            if (line.amount() == null || line.amount().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessException("INVALID_LEDGER_AMOUNT",
                        "Ledger entry amount must be strictly positive");
            }
            if (line.entryType() == LedgerEntryType.DEBIT) {
                totalDebit = totalDebit.add(line.amount());
            } else {
                totalCredit = totalCredit.add(line.amount());
            }
        }

        if (totalDebit.compareTo(totalCredit) != 0) {
            throw new BusinessException("UNBALANCED_LEDGER_ENTRY",
                    "Total debits (" + totalDebit + ") must equal total credits (" + totalCredit + ")");
        }

        List<LedgerEntry> entries = lines.stream()
                .map(line -> new LedgerEntry(
                        transaction,
                        line.ledgerAccount(),
                        line.entryType(),
                        line.amount(),
                        line.currency(),
                        line.description()
                ))
                .toList();

        return ledgerEntryRepository.saveAll(entries);
    }

    @Transactional(readOnly = true)
    public BigDecimal calculateLedgerBalance(Long ledgerAccountId) {
        BigDecimal balance = ledgerEntryRepository.calculateLiabilityBalance(ledgerAccountId);
        return balance != null ? balance : BigDecimal.ZERO;
    }

    @Transactional(readOnly = true)
    public TransactionLedgerResponse getTransactionLedger(String reference) {
        Transaction tx = transactionRepository.findWithAccountsByReference(reference)
                .orElseThrow(() -> new ResourceNotFoundException("Transaction not found with reference: " + reference));

        if (!SecurityUtils.isAdmin()) {
            Long currentUserId = SecurityUtils.currentUserId();
            boolean ownsSource = tx.getSourceAccount() != null
                    && currentUserId.equals(tx.getSourceAccount().getCustomer().getUserId());
            boolean ownsDest = tx.getDestinationAccount() != null
                    && currentUserId.equals(tx.getDestinationAccount().getCustomer().getUserId());
            if (!ownsSource && !ownsDest) {
                SecurityUtils.assertAdminOrOwner(null);
            }
        }

        List<LedgerEntryResponse> entries = ledgerEntryRepository.findByTransactionReferenceOrderByIdAsc(reference)
                .stream()
                .map(LedgerEntryResponse::from)
                .toList();

        BigDecimal totalDebit = entries.stream()
                .filter(e -> e.entryType() == LedgerEntryType.DEBIT)
                .map(LedgerEntryResponse::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal totalCredit = entries.stream()
                .filter(e -> e.entryType() == LedgerEntryType.CREDIT)
                .map(LedgerEntryResponse::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return new TransactionLedgerResponse(
                reference,
                entries,
                totalDebit,
                totalCredit,
                totalDebit.compareTo(totalCredit) == 0
        );
    }
}
