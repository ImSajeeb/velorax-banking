package com.velorax.statement.service;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import com.velorax.account.entity.Account;
import com.velorax.account.repository.AccountRepository;
import com.velorax.common.exception.BusinessException;
import com.velorax.common.exception.ResourceNotFoundException;
import com.velorax.ledger.entity.LedgerEntry;
import com.velorax.ledger.entity.LedgerEntryType;
import com.velorax.ledger.repository.LedgerEntryRepository;
import com.velorax.security.SecurityUtils;
import com.velorax.statement.dto.AccountStatementResponse;
import com.velorax.statement.dto.StatementEntryItem;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

@Service
public class StatementService {

    private static final DateTimeFormatter DATE_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneOffset.UTC);

    private final AccountRepository accountRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final JdbcTemplate jdbcTemplate;
    private final Clock clock;
    private final boolean mysqlDatabase;

    public StatementService(
            AccountRepository accountRepository,
            LedgerEntryRepository ledgerEntryRepository,
            JdbcTemplate jdbcTemplate,
            DataSource dataSource,
            Clock clock) {
        this.accountRepository = accountRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.clock = clock;
        this.mysqlDatabase = detectMySql(dataSource);
    }

    @Transactional(readOnly = true)
    public AccountStatementResponse generateStatement(Long accountId, Instant from, Instant to) {
        Account account = accountRepository.findWithDetailsById(accountId)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found with id: " + accountId));
        SecurityUtils.assertAdminOrOwner(account.getCustomer().getUserId());
        if (!SecurityUtils.isAdmin() && account.isDeleted()) {
            throw new ResourceNotFoundException("Account not found with id: " + accountId);
        }

        Instant end = to != null ? to : clock.instant();
        Instant start = from != null ? from : end.minus(30, ChronoUnit.DAYS);
        if (start.isAfter(end)) {
            throw new BusinessException("INVALID_DATE_RANGE", "Statement start date must not be after end date");
        }

        // Use the MySQL stored procedure in production; fall back to JPA queries for H2 integration tests.
        StatementData data = mysqlDatabase
                ? fetchViaStoredProcedure(account, start, end)
                : fetchViaJpa(account, start, end);

        BigDecimal totalDebit = data.entries().stream()
                .map(StatementEntryItem::debit)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalCredit = data.entries().stream()
                .map(StatementEntryItem::credit)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal closingBalance = data.entries().isEmpty()
                ? data.openingBalance()
                : data.entries().get(data.entries().size() - 1).runningBalance();

        String customerName = account.getCustomer().getFirstName() + " " + account.getCustomer().getLastName();
        return new AccountStatementResponse(
                account.getId(),
                account.getAccountNumber(),
                customerName,
                account.getAccountType().getName(),
                account.getCurrency(),
                start,
                end,
                data.openingBalance(),
                closingBalance,
                totalDebit,
                totalCredit,
                data.entries()
        );
    }

    @Transactional(readOnly = true)
    public byte[] exportCsv(Long accountId, Instant from, Instant to) {
        AccountStatementResponse statement = generateStatement(accountId, from, to);
        requireNonEmptyEntries(statement);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (OutputStreamWriter writer = new OutputStreamWriter(out, StandardCharsets.UTF_8);
             CSVPrinter printer = new CSVPrinter(writer, CSVFormat.Builder.create(CSVFormat.DEFAULT)
                     .setHeader("Date (UTC)", "Transaction Reference", "Type", "Description",
                             "Debit", "Credit", "Running Balance")
                     .get())) {
            for (StatementEntryItem item : statement.entries()) {
                printer.printRecord(
                        DATE_FORMATTER.format(item.entryDate()),
                        item.transactionReference(),
                        item.transactionType(),
                        item.description(),
                        item.debit(),
                        item.credit(),
                        item.runningBalance()
                );
            }
            printer.flush();
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to generate CSV statement", e);
        }
    }

    @Transactional(readOnly = true)
    public byte[] exportPdf(Long accountId, Instant from, Instant to) {
        AccountStatementResponse statement = generateStatement(accountId, from, to);
        requireNonEmptyEntries(statement);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4, 36, 36, 40, 36);
        try {
            PdfWriter.getInstance(document, out);
            document.open();

            Font titleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16, new Color(15, 45, 92));
            Font subtitleFont = FontFactory.getFont(FontFactory.HELVETICA, 10, Color.DARK_GRAY);
            Font headerFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, Color.WHITE);
            Font cellFont = FontFactory.getFont(FontFactory.HELVETICA, 8.5f, Color.BLACK);

            Paragraph title = new Paragraph("VeloraX Core Banking - Account Statement", titleFont);
            title.setSpacingAfter(6f);
            document.add(title);

            document.add(new Paragraph("Account Number: " + statement.accountNumber()
                    + " (" + statement.accountType() + " - " + statement.currency() + ")", subtitleFont));
            document.add(new Paragraph("Customer: " + statement.customerName(), subtitleFont));
            document.add(new Paragraph("Period: " + DATE_FORMATTER.format(statement.periodStart())
                    + " to " + DATE_FORMATTER.format(statement.periodEnd()), subtitleFont));
            Paragraph balances = new Paragraph(
                    "Opening Balance: " + statement.openingBalance() + " " + statement.currency()
                            + "   |   Closing Balance: " + statement.closingBalance() + " " + statement.currency(),
                    subtitleFont);
            balances.setSpacingAfter(12f);
            document.add(balances);

            PdfPTable table = new PdfPTable(new float[]{2.2f, 2.3f, 1.4f, 3.0f, 1.5f, 1.5f, 1.7f});
            table.setWidthPercentage(100);
            String[] headers = {"Date (UTC)", "Reference", "Type", "Description", "Debit", "Credit", "Balance"};
            for (String h : headers) {
                PdfPCell cell = new PdfPCell(new Phrase(h, headerFont));
                cell.setBackgroundColor(new Color(15, 45, 92));
                cell.setPadding(5f);
                cell.setHorizontalAlignment(Element.ALIGN_LEFT);
                table.addCell(cell);
            }

            for (StatementEntryItem item : statement.entries()) {
                addCell(table, DATE_FORMATTER.format(item.entryDate()), cellFont, Element.ALIGN_LEFT);
                addCell(table, item.transactionReference(), cellFont, Element.ALIGN_LEFT);
                addCell(table, item.transactionType(), cellFont, Element.ALIGN_LEFT);
                addCell(table, item.description(), cellFont, Element.ALIGN_LEFT);
                addCell(table, item.debit().toPlainString(), cellFont, Element.ALIGN_RIGHT);
                addCell(table, item.credit().toPlainString(), cellFont, Element.ALIGN_RIGHT);
                addCell(table, item.runningBalance().toPlainString(), cellFont, Element.ALIGN_RIGHT);
            }

            document.add(table);
            document.close();
            return out.toByteArray();
        } catch (DocumentException e) {
            throw new IllegalStateException("Failed to generate PDF statement", e);
        }
    }

    private void requireNonEmptyEntries(AccountStatementResponse statement) {
        if (statement.entries() == null || statement.entries().isEmpty()) {
            throw new BusinessException(
                    "EMPTY_STATEMENT",
                    "Cannot export an empty statement. No posted transactions found in the selected date range."
            );
        }
    }

    private void addCell(PdfPTable table, String text, Font font, int align) {
        PdfPCell cell = new PdfPCell(new Phrase(text != null ? text : "", font));
        cell.setPadding(4f);
        cell.setHorizontalAlignment(align);
        table.addCell(cell);
    }

    private StatementData fetchViaStoredProcedure(Account account, Instant start, Instant end) {
        final BigDecimal[] openingHolder = {null};
        List<StatementEntryItem> entries = jdbcTemplate.query(
                "CALL sp_generate_account_statement(?, ?, ?)",
                ps -> {
                    ps.setLong(1, account.getId());
                    ps.setTimestamp(2, Timestamp.from(start));
                    ps.setTimestamp(3, Timestamp.from(end));
                },
                (rs, rowNum) -> {
                    if (openingHolder[0] == null) {
                        openingHolder[0] = rs.getBigDecimal("opening_balance");
                    }
                    Timestamp ts = rs.getTimestamp("entry_date");
                    return new StatementEntryItem(
                            ts.toInstant(),
                            rs.getString("transaction_reference"),
                            rs.getString("transaction_type"),
                            rs.getString("description"),
                            rs.getBigDecimal("debit"),
                            rs.getBigDecimal("credit"),
                            rs.getBigDecimal("running_balance")
                    );
                }
        );

        // When the window has no entries, the stored procedure returns zero rows, so query opening balance directly.
        BigDecimal opening = openingHolder[0];
        if (opening == null) {
            opening = ledgerEntryRepository.calculateOpeningBalanceBefore(account.getLedgerAccount().getId(), start);
        }
        return new StatementData(opening != null ? opening : BigDecimal.ZERO, entries);
    }

    private StatementData fetchViaJpa(Account account, Instant start, Instant end) {
        BigDecimal opening = ledgerEntryRepository.calculateOpeningBalanceBefore(
                account.getLedgerAccount().getId(), start);
        if (opening == null) {
            opening = BigDecimal.ZERO;
        }
        List<LedgerEntry> ledgerEntries = ledgerEntryRepository.findStatementEntriesBetween(
                account.getLedgerAccount().getId(), start, end);

        BigDecimal running = opening;
        List<StatementEntryItem> items = new ArrayList<>(ledgerEntries.size());
        for (LedgerEntry entry : ledgerEntries) {
            BigDecimal debit = BigDecimal.ZERO;
            BigDecimal credit = BigDecimal.ZERO;
            if (entry.getEntryType() == LedgerEntryType.CREDIT) {
                credit = entry.getAmount();
                running = running.add(credit);
            } else {
                debit = entry.getAmount();
                running = running.subtract(debit);
            }
            String desc = entry.getDescription() != null
                    ? entry.getDescription()
                    : entry.getTransaction().getDescription();
            items.add(new StatementEntryItem(
                    entry.getCreatedAt(),
                    entry.getTransaction().getReference(),
                    entry.getTransaction().getType().name(),
                    desc != null ? desc : entry.getTransaction().getType().name(),
                    debit,
                    credit,
                    running
            ));
        }
        return new StatementData(opening, items);
    }

    private boolean detectMySql(DataSource dataSource) {
        try (Connection conn = dataSource.getConnection()) {
            String product = conn.getMetaData().getDatabaseProductName();
            return product != null && product.toLowerCase().contains("mysql");
        } catch (SQLException ex) {
            return false;
        }
    }

    private record StatementData(BigDecimal openingBalance, List<StatementEntryItem> entries) {
    }
}
