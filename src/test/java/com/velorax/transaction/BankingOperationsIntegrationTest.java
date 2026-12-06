package com.velorax.transaction;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.velorax.support.TestDataSeeder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class BankingOperationsIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private TestDataSeeder seeder;

    private String adminToken;

    @BeforeEach
    void setUp() {
        adminToken = seeder.ensureAdminToken("admin_ops");
    }

    @Test
    void fullDepositWithdrawalTransferReversalStatementAndReportingFlow() throws Exception {
        String s1 = UUID.randomUUID().toString().substring(0, 8);
        String s2 = UUID.randomUUID().toString().substring(0, 8);

        // Register Customer A and Customer B
        MvcResult regA = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "custA_%s",
                                  "password": "Password123!",
                                  "firstName": "Tariq",
                                  "lastName": "Hasan",
                                  "email": "custa_%s@example.com",
                                  "phone": "+88016%s",
                                  "nationalId": "NID-A-%s",
                                  "dateOfBirth": "1992-01-10"
                                }
                                """.formatted(s1, s1, s1.replaceAll("[^0-9]", "3") + "11", s1)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode nodeA = objectMapper.readTree(regA.getResponse().getContentAsString()).at("/data");
        String tokenA = nodeA.get("accessToken").asText();
        long custAId = seeder.approveCustomerByUserId(nodeA.get("userId").asLong());

        MvcResult regB = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "custB_%s",
                                  "password": "Password123!",
                                  "firstName": "Nadia",
                                  "lastName": "Islam",
                                  "email": "custb_%s@example.com",
                                  "phone": "+88015%s",
                                  "nationalId": "NID-B-%s",
                                  "dateOfBirth": "1995-08-22"
                                }
                                """.formatted(s2, s2, s2.replaceAll("[^0-9]", "4") + "22", s2)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode nodeB = objectMapper.readTree(regB.getResponse().getContentAsString()).at("/data");
        String tokenB = nodeB.get("accessToken").asText();
        long custBId = seeder.approveCustomerByUserId(nodeB.get("userId").asLong());

        // Admin opens Savings account for A and Current account for B
        MvcResult accARes = mockMvc.perform(post("/api/v1/accounts")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId": %d, "accountTypeCode": "SAVINGS", "currency": "BDT"}
                                """.formatted(custAId)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode accANode = objectMapper.readTree(accARes.getResponse().getContentAsString()).at("/data");
        long accAId = accANode.get("id").asLong();
        String accANum = accANode.get("accountNumber").asText();

        MvcResult accBRes = mockMvc.perform(post("/api/v1/accounts")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId": %d, "accountTypeCode": "CURRENT", "currency": "BDT"}
                                """.formatted(custBId)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode accBNode = objectMapper.readTree(accBRes.getResponse().getContentAsString()).at("/data");
        long accBId = accBNode.get("id").asLong();
        String accBNum = accBNode.get("accountNumber").asText();

        // 1. Deposit 20,000 into Account A
        MvcResult depRes = mockMvc.perform(post("/api/v1/transactions/deposit")
                        .header("Authorization", "Bearer " + tokenA)
                        .header("Idempotency-Key", "dep-" + s1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"accountNumber": "%s", "amount": 20000.00, "currency": "BDT", "description": "Initial deposit"}
                                """.formatted(accANum)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.type").value("DEPOSIT"))
                .andExpect(jsonPath("$.data.status").value("POSTED"))
                .andReturn();
        String depRef = objectMapper.readTree(depRes.getResponse().getContentAsString()).at("/data/reference").asText();

        // Verify double-entry ledger for deposit
        mockMvc.perform(get("/api/v1/ledger/transactions/" + depRef)
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.balanced").value(true))
                .andExpect(jsonPath("$.data.totalDebit").value(20000.00))
                .andExpect(jsonPath("$.data.totalCredit").value(20000.00));

        // 2. Withdraw 3,000 from Account A -> balance becomes 17,000
        mockMvc.perform(post("/api/v1/transactions/withdrawal")
                        .header("Authorization", "Bearer " + tokenA)
                        .header("Idempotency-Key", "wd-" + s1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"accountNumber": "%s", "amount": 3000.00, "currency": "BDT", "description": "ATM cash"}
                                """.formatted(accANum)))
                .andExpect(status().isCreated());

        // 3. Reject withdrawal exceeding balance (25,000) and minimum balance violation (16,600 leaves 400 < 500)
        mockMvc.perform(post("/api/v1/transactions/withdrawal")
                        .header("Authorization", "Bearer " + tokenA)
                        .header("Idempotency-Key", "wd-over-" + s1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"accountNumber": "%s", "amount": 25000.00, "currency": "BDT"}
                                """.formatted(accANum)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("INSUFFICIENT_FUNDS"));

        mockMvc.perform(post("/api/v1/transactions/withdrawal")
                        .header("Authorization", "Bearer " + tokenA)
                        .header("Idempotency-Key", "wd-min-" + s1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"accountNumber": "%s", "amount": 16600.00, "currency": "BDT"}
                                """.formatted(accANum)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("MINIMUM_BALANCE_VIOLATION"));

        // 4. Reject self-transfer
        mockMvc.perform(post("/api/v1/transactions/transfer")
                        .header("Authorization", "Bearer " + tokenA)
                        .header("Idempotency-Key", "tr-self-" + s1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fromAccount": "%s", "toAccount": "%s", "amount": 1000.00, "currency": "BDT"}
                                """.formatted(accANum, accANum)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("SELF_TRANSFER_NOT_ALLOWED"));

        // 5. Transfer 5,000 from A to B -> A=12,000, B=5,000
        MvcResult trRes = mockMvc.perform(post("/api/v1/transactions/transfer")
                        .header("Authorization", "Bearer " + tokenA)
                        .header("Idempotency-Key", "tr-" + s1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fromAccount": "%s", "toAccount": "%s", "amount": 5000.00, "currency": "BDT", "description": "Rent payment"}
                                """.formatted(accANum, accBNum)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.type").value("TRANSFER"))
                .andReturn();
        String trRef = objectMapper.readTree(trRes.getResponse().getContentAsString()).at("/data/reference").asText();

        mockMvc.perform(get("/api/v1/accounts/" + accAId + "/balance")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.storedBalance").value(12000.00))
                .andExpect(jsonPath("$.data.ledgerBalance").value(12000.00))
                .andExpect(jsonPath("$.data.reconciled").value(true));

        mockMvc.perform(get("/api/v1/accounts/" + accBId + "/balance")
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.storedBalance").value(5000.00))
                .andExpect(jsonPath("$.data.ledgerBalance").value(5000.00))
                .andExpect(jsonPath("$.data.reconciled").value(true));

        // 6. Admin freezes Account B -> transfer to frozen Account B fails
        mockMvc.perform(patch("/api/v1/accounts/" + accBId + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"FROZEN\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/transactions/transfer")
                        .header("Authorization", "Bearer " + tokenA)
                        .header("Idempotency-Key", "tr-frozen-" + s1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fromAccount": "%s", "toAccount": "%s", "amount": 100.00, "currency": "BDT"}
                                """.formatted(accANum, accBNum)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("ACCOUNT_NOT_ACTIVE"));

        // Reactivate B, then Admin reverses the 5,000 transfer -> A=17,000, B=0
        mockMvc.perform(patch("/api/v1/accounts/" + accBId + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"ACTIVE\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/transactions/" + trRef + "/reverse")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\": \"Duplicate transfer correction\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.type").value("REVERSAL"))
                .andExpect(jsonPath("$.data.reversedTransactionReference").value(trRef));

        mockMvc.perform(get("/api/v1/accounts/" + accAId + "/balance")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.storedBalance").value(17000.00))
                .andExpect(jsonPath("$.data.ledgerBalance").value(17000.00))
                .andExpect(jsonPath("$.data.reconciled").value(true));

        mockMvc.perform(get("/api/v1/accounts/" + accBId + "/balance")
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.storedBalance").value(0.00))
                .andExpect(jsonPath("$.data.ledgerBalance").value(0.00))
                .andExpect(jsonPath("$.data.reconciled").value(true));

        // 7. Statement JSON, CSV, PDF (supports date-only yyyy-MM-dd bounds and omits time in exports)
        String todayUtc = LocalDate.now(ZoneOffset.UTC).toString();
        mockMvc.perform(get("/api/v1/accounts/" + accAId + "/statement")
                        .param("from", todayUtc)
                        .param("to", todayUtc)
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.closingBalance").value(17000.00))
                .andExpect(jsonPath("$.data.entries.length()").value(4));

        MvcResult csvRes = mockMvc.perform(get("/api/v1/accounts/" + accAId + "/statement/csv")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andReturn();
        String csvBody = csvRes.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(csvBody).contains("Date (UTC),Transaction Reference,Type,Description,Debit,Credit,Running Balance");
        assertThat(csvBody).contains(todayUtc + "," + depRef);
        assertThat(csvBody).doesNotContain(todayUtc + " ");

        MvcResult pdfRes = mockMvc.perform(get("/api/v1/accounts/" + accAId + "/statement/pdf")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andReturn();
        byte[] pdfBytes = pdfRes.getResponse().getContentAsByteArray();
        assertThat(new String(pdfBytes, 0, 4, StandardCharsets.US_ASCII)).isEqualTo("%PDF");

        // Empty statement (date range with no transactions) cannot be exported as CSV or PDF
        String emptyDate = LocalDate.now(ZoneOffset.UTC).minusDays(10).toString();
        mockMvc.perform(get("/api/v1/accounts/" + accAId + "/statement/csv")
                        .param("from", emptyDate)
                        .param("to", emptyDate)
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("EMPTY_STATEMENT"));

        mockMvc.perform(get("/api/v1/accounts/" + accAId + "/statement/pdf")
                        .param("from", emptyDate)
                        .param("to", emptyDate)
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("EMPTY_STATEMENT"));

        // 8. Admin reporting & reconciliation
        mockMvc.perform(get("/api/v1/reports/reconciliation")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.discrepantAccounts").value(0));

        mockMvc.perform(get("/api/v1/reports/monthly-summary")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items").isArray());

        mockMvc.perform(get("/api/v1/audit-logs")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").isArray());
    }
}
