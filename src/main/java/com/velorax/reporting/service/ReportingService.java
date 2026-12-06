package com.velorax.reporting.service;

import com.velorax.account.dto.AccountBalanceResponse;
import com.velorax.account.entity.Account;
import com.velorax.account.entity.AccountStatus;
import com.velorax.account.repository.AccountRepository;
import com.velorax.common.exception.BusinessException;
import com.velorax.common.exception.ResourceNotFoundException;
import com.velorax.customer.entity.Customer;
import com.velorax.customer.repository.CustomerRepository;
import com.velorax.ledger.service.LedgerService;
import com.velorax.reporting.dto.CustomerAccountSummaryItem;
import com.velorax.reporting.dto.DailyVolumeItem;
import com.velorax.reporting.dto.MonthlySummaryItem;
import com.velorax.reporting.dto.MonthlySummaryResponse;
import com.velorax.reporting.dto.ReconciliationReportResponse;
import com.velorax.reporting.dto.StatusSummaryItem;
import com.velorax.security.SecurityUtils;
import com.velorax.transaction.entity.Transaction;
import com.velorax.transaction.entity.TransactionStatus;
import com.velorax.transaction.entity.TransactionType;
import com.velorax.transaction.repository.TransactionRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Generates financial summaries, daily volumes, and ledger-reconciliation reports.
 */
@Service
public class ReportingService {

    private final TransactionRepository transactionRepository;
    private final AccountRepository accountRepository;
    private final CustomerRepository customerRepository;
    private final LedgerService ledgerService;
    private final JdbcTemplate jdbcTemplate;
    private final Clock clock;
    private final boolean mysqlDatabase;

    public ReportingService(
            TransactionRepository transactionRepository,
            AccountRepository accountRepository,
            CustomerRepository customerRepository,
            LedgerService ledgerService,
            JdbcTemplate jdbcTemplate,
            DataSource dataSource,
            Clock clock) {
        this.transactionRepository = transactionRepository;
        this.accountRepository = accountRepository;
        this.customerRepository = customerRepository;
        this.ledgerService = ledgerService;
        this.jdbcTemplate = jdbcTemplate;
        this.clock = clock;
        this.mysqlDatabase = detectMySql(dataSource);
    }

    @Transactional(readOnly = true)
    public MonthlySummaryResponse getMonthlySummary(int year, int month) {
        if (month < 1 || month > 12) {
            throw new BusinessException("INVALID_MONTH", "Month must be between 1 and 12");
        }
        if (year < 2000 || year > 2100) {
            throw new BusinessException("INVALID_YEAR", "Year must be between 2000 and 2100");
        }

        List<MonthlySummaryItem> items = mysqlDatabase
                ? fetchMonthlyViaProcedure(year, month)
                : fetchMonthlyViaJpa(year, month);

        long totalCount = items.stream().mapToLong(MonthlySummaryItem::transactionCount).sum();
        BigDecimal totalPostedVolume = items.stream()
                .filter(i -> i.transactionStatus() == TransactionStatus.POSTED)
                .map(MonthlySummaryItem::totalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return new MonthlySummaryResponse(year, month, totalCount, totalPostedVolume, items);
    }

    @Transactional(readOnly = true)
    public List<CustomerAccountSummaryItem> getCustomerAccountSummary(Long customerId) {
        Customer customer = customerRepository.findById(customerId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found with id: " + customerId));
        SecurityUtils.assertAdminOrOwner(customer.getUserId());

        boolean admin = SecurityUtils.isAdmin();

        if (mysqlDatabase) {
            List<CustomerAccountSummaryItem> rows = jdbcTemplate.query(
                    "CALL sp_get_customer_account_summary(?)",
                    ps -> ps.setLong(1, customerId),
                    (rs, rowNum) -> {
                        Timestamp openedTs = rs.getTimestamp("opened_at");
                        return new CustomerAccountSummaryItem(
                                rs.getLong("account_id"),
                                rs.getString("account_number"),
                                rs.getString("account_type_code"),
                                rs.getString("account_type_name"),
                                rs.getString("currency"),
                                AccountStatus.valueOf(rs.getString("status")),
                                rs.getBigDecimal("stored_balance"),
                                rs.getBigDecimal("ledger_balance"),
                                rs.getBigDecimal("discrepancy"),
                                openedTs != null ? openedTs.toInstant() : null
                        );
                    }
            );
            if (admin) {
                return rows;
            }
            java.util.Set<Long> visibleIds = accountRepository.findByCustomerIdAndDeletedAtIsNullOrderByIdAsc(customerId)
                    .stream()
                    .map(Account::getId)
                    .collect(Collectors.toSet());
            return rows.stream().filter(r -> visibleIds.contains(r.accountId())).toList();
        }

        List<Account> accounts = admin
                ? accountRepository.findByCustomerIdOrderByIdAsc(customerId)
                : accountRepository.findByCustomerIdAndDeletedAtIsNullOrderByIdAsc(customerId);
        return accounts.stream()
                .map(a -> {
                    BigDecimal ledgerBal = ledgerService.calculateLedgerBalance(a.getLedgerAccount().getId());
                    BigDecimal discrepancy = a.getBalance().subtract(ledgerBal);
                    return new CustomerAccountSummaryItem(
                            a.getId(),
                            a.getAccountNumber(),
                            a.getAccountType().getCode(),
                            a.getAccountType().getName(),
                            a.getCurrency(),
                            a.getStatus(),
                            a.getBalance(),
                            ledgerBal,
                            discrepancy,
                            a.getOpenedAt()
                    );
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public List<DailyVolumeItem> getDailyVolume(Instant from, Instant to) {
        Instant end = to != null ? to : clock.instant();
        Instant start = from != null ? from : end.minus(30, ChronoUnit.DAYS);
        if (start.isAfter(end)) {
            throw new BusinessException("INVALID_DATE_RANGE", "Start date must not be after end date");
        }

        List<Transaction> txs = transactionRepository.findAllBetween(start, end);
        Map<LocalDate, List<Transaction>> byDate = txs.stream()
                .filter(t -> t.getStatus() == TransactionStatus.POSTED)
                .collect(Collectors.groupingBy(
                        t -> LocalDate.ofInstant(t.getCreatedAt(), ZoneOffset.UTC),
                        TreeMap::new,
                        Collectors.toList()
                ));

        return byDate.entrySet().stream()
                .map(entry -> {
                    BigDecimal sum = entry.getValue().stream()
                            .map(Transaction::getAmount)
                            .reduce(BigDecimal.ZERO, BigDecimal::add);
                    return new DailyVolumeItem(entry.getKey(), entry.getValue().size(), sum);
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public List<StatusSummaryItem> getStatusSummary() {
        return transactionRepository.findStatusSummaryRows().stream()
                .map(row -> new StatusSummaryItem(
                        (TransactionStatus) row[0],
                        ((Number) row[1]).longValue(),
                        (BigDecimal) row[2]
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public ReconciliationReportResponse getReconciliationReport() {
        List<AccountBalanceResponse> accounts = accountRepository.findAll().stream()
                .map(account -> {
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
                })
                .toList();

        int reconciled = (int) accounts.stream().filter(AccountBalanceResponse::reconciled).count();
        return new ReconciliationReportResponse(
                accounts.size(),
                reconciled,
                accounts.size() - reconciled,
                accounts
        );
    }

    private List<MonthlySummaryItem> fetchMonthlyViaProcedure(int year, int month) {
        return jdbcTemplate.query(
                "CALL sp_get_monthly_transaction_summary(?, ?)",
                ps -> {
                    ps.setInt(1, year);
                    ps.setInt(2, month);
                },
                (rs, rowNum) -> new MonthlySummaryItem(
                        TransactionType.valueOf(rs.getString("transaction_type")),
                        TransactionStatus.valueOf(rs.getString("transaction_status")),
                        rs.getLong("transaction_count"),
                        rs.getBigDecimal("total_amount")
                )
        );
    }

    private List<MonthlySummaryItem> fetchMonthlyViaJpa(int year, int month) {
        YearMonth ym = YearMonth.of(year, month);
        Instant start = ym.atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant end = ym.plusMonths(1).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();

        return transactionRepository.findMonthlySummaryRows(start, end).stream()
                .map(row -> new MonthlySummaryItem(
                        (TransactionType) row[0],
                        (TransactionStatus) row[1],
                        ((Number) row[2]).longValue(),
                        (BigDecimal) row[3]
                ))
                .toList();
    }

    private boolean detectMySql(DataSource dataSource) {
        try (Connection conn = dataSource.getConnection()) {
            String product = conn.getMetaData().getDatabaseProductName();
            return product != null && product.toLowerCase().contains("mysql");
        } catch (SQLException ex) {
            return false;
        }
    }
}
