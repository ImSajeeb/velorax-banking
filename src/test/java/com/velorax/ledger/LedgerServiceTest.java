package com.velorax.ledger;

import com.velorax.common.exception.BusinessException;
import com.velorax.ledger.dto.LedgerPostingLine;
import com.velorax.ledger.entity.AccountCategory;
import com.velorax.ledger.entity.LedgerAccount;
import com.velorax.ledger.entity.LedgerEntry;
import com.velorax.ledger.entity.LedgerEntryType;
import com.velorax.ledger.entity.NormalBalance;
import com.velorax.ledger.repository.LedgerAccountRepository;
import com.velorax.ledger.repository.LedgerEntryRepository;
import com.velorax.ledger.service.LedgerService;
import com.velorax.transaction.entity.Transaction;
import com.velorax.transaction.entity.TransactionStatus;
import com.velorax.transaction.entity.TransactionType;
import com.velorax.transaction.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LedgerServiceTest {

    @Mock
    private LedgerAccountRepository ledgerAccountRepository;
    @Mock
    private LedgerEntryRepository ledgerEntryRepository;
    @Mock
    private TransactionRepository transactionRepository;

    private LedgerService ledgerService;
    private LedgerAccount cashAccount;
    private LedgerAccount customerLiability;
    private Transaction sampleTransaction;

    @BeforeEach
    void setUp() {
        ledgerService = new LedgerService(ledgerAccountRepository, ledgerEntryRepository, transactionRepository);
        cashAccount = new LedgerAccount(
                "1000-CASH-SETTLEMENT", "Cash Vault", AccountCategory.ASSET, NormalBalance.DEBIT, true, "BDT");
        customerLiability = new LedgerAccount(
                "2000-CUST-1000000001", "Customer Liability", AccountCategory.LIABILITY, NormalBalance.CREDIT, false, "BDT");
        sampleTransaction = new Transaction(
                "TXN-TEST-001",
                TransactionType.DEPOSIT,
                TransactionStatus.POSTED,
                null,
                null,
                new BigDecimal("1000.0000"),
                "BDT",
                "Test deposit",
                null,
                null,
                Instant.now()
        );
    }

    @Test
    void postBalancedEntries_succeedsWhenDebitEqualsCredit() {
        when(ledgerEntryRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        List<LedgerEntry> saved = ledgerService.postBalancedEntries(sampleTransaction, List.of(
                new LedgerPostingLine(cashAccount, LedgerEntryType.DEBIT, new BigDecimal("1000.0000"), "BDT", "Cash in"),
                new LedgerPostingLine(customerLiability, LedgerEntryType.CREDIT, new BigDecimal("1000.0000"), "BDT", "Liability up")
        ));

        assertThat(saved).hasSize(2);
        verify(ledgerEntryRepository).saveAll(anyList());
    }

    @Test
    void postBalancedEntries_rejectsUnbalancedLines() {
        assertThatThrownBy(() -> ledgerService.postBalancedEntries(sampleTransaction, List.of(
                new LedgerPostingLine(cashAccount, LedgerEntryType.DEBIT, new BigDecimal("1000.0000"), "BDT", "Cash in"),
                new LedgerPostingLine(customerLiability, LedgerEntryType.CREDIT, new BigDecimal("900.0000"), "BDT", "Mismatch")
        )))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Total debits");
    }

    @Test
    void postBalancedEntries_rejectsNonPositiveAmounts() {
        assertThatThrownBy(() -> ledgerService.postBalancedEntries(sampleTransaction, List.of(
                new LedgerPostingLine(cashAccount, LedgerEntryType.DEBIT, BigDecimal.ZERO, "BDT", "Zero"),
                new LedgerPostingLine(customerLiability, LedgerEntryType.CREDIT, BigDecimal.ZERO, "BDT", "Zero")
        )))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("strictly positive");
    }

    @Test
    void postBalancedEntries_rejectsSingleLineEntry() {
        assertThatThrownBy(() -> ledgerService.postBalancedEntries(sampleTransaction, List.of(
                new LedgerPostingLine(cashAccount, LedgerEntryType.DEBIT, new BigDecimal("500.00"), "BDT", "Single")
        )))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("at least two");
    }
}
