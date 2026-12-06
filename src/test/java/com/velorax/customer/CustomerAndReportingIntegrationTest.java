package com.velorax.customer;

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

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CustomerAndReportingIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private TestDataSeeder seeder;

    private String adminToken;

    @BeforeEach
    void setUp() {
        adminToken = seeder.ensureAdminToken("admin_cust");
    }

    @Test
    void customerLifecycleAccountClosureDailyLimitAndReportsWorkEndToEnd() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String digits = suffix.replaceAll("[^0-9]", "6") + "33";

        // Admin creates a customer profile
        MvcResult createRes = mockMvc.perform(post("/api/v1/customers")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "firstName": "Farhan",
                                  "lastName": "Ahmed",
                                  "email": "farhan_%s@example.com",
                                  "phone": "+88013%s",
                                  "nationalId": "NID-F-%s",
                                  "dateOfBirth": "1990-11-05",
                                  "address": "Chattogram"
                                }
                                """.formatted(suffix, digits, suffix)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                .andReturn();

        JsonNode customerNode = objectMapper.readTree(createRes.getResponse().getContentAsString()).at("/data");
        long customerId = customerNode.get("id").asLong();

        // Admin searches customers
        mockMvc.perform(get("/api/v1/customers?query=Farhan")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").isNotEmpty());

        // Admin updates customer profile
        mockMvc.perform(put("/api/v1/customers/" + customerId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "firstName": "Farhan",
                                  "lastName": "Ahmed",
                                  "email": "farhan_%s@example.com",
                                  "phone": "+88013%s",
                                  "address": "Sylhet"
                                }
                                """.formatted(suffix, digits)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.address").value("Sylhet"));

        // Admin opens a Savings account for Farhan
        MvcResult accRes = mockMvc.perform(post("/api/v1/accounts")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId": %d, "accountTypeCode": "SAVINGS", "currency": "BDT"}
                                """.formatted(customerId)))
                .andExpect(status().isCreated())
                .andReturn();
        long accountId = objectMapper.readTree(accRes.getResponse().getContentAsString()).at("/data/id").asLong();
        String accountNumber = objectMapper.readTree(accRes.getResponse().getContentAsString()).at("/data/accountNumber").asText();

        // Deposit 150,000 BDT, then test SAVINGS daily withdrawal limit (100,000 BDT)
        mockMvc.perform(post("/api/v1/transactions/deposit")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("Idempotency-Key", "dep-lim-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"accountNumber": "%s", "amount": 150000.00, "currency": "BDT"}
                                """.formatted(accountNumber)))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/transactions/withdrawal")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("Idempotency-Key", "wd-lim-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"accountNumber": "%s", "amount": 110000.00, "currency": "BDT"}
                                """.formatted(accountNumber)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("DAILY_WITHDRAWAL_LIMIT_EXCEEDED"));

        // Cannot close account while balance is non-zero
        mockMvc.perform(patch("/api/v1/accounts/" + accountId + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"CLOSED\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("NON_ZERO_BALANCE_CLOSE"));

        // Open a second zero-balance account, close it, and verify reopening fails
        MvcResult zeroAccRes = mockMvc.perform(post("/api/v1/accounts")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId": %d, "accountTypeCode": "CURRENT", "currency": "BDT"}
                                """.formatted(customerId)))
                .andExpect(status().isCreated())
                .andReturn();
        long zeroAccId = objectMapper.readTree(zeroAccRes.getResponse().getContentAsString()).at("/data/id").asLong();

        mockMvc.perform(patch("/api/v1/accounts/" + zeroAccId + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"CLOSED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CLOSED"));

        mockMvc.perform(patch("/api/v1/accounts/" + zeroAccId + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"ACTIVE\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("ACCOUNT_ALREADY_CLOSED"));

        // Reporting & history endpoints
        mockMvc.perform(get("/api/v1/reports/customer-accounts/" + customerId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2));

        mockMvc.perform(get("/api/v1/reports/daily-volume")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isArray());

        mockMvc.perform(get("/api/v1/reports/status-summary")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isArray());

        mockMvc.perform(get("/api/v1/transactions/history?type=DEPOSIT&status=POSTED&accountNumber=" + accountNumber)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(1));

        // Suspend customer
        mockMvc.perform(patch("/api/v1/customers/" + customerId + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"SUSPENDED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SUSPENDED"));
    }
}
