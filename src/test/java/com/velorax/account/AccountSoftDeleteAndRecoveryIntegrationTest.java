package com.velorax.account;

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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AccountSoftDeleteAndRecoveryIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private TestDataSeeder seeder;

    private String adminToken;

    @BeforeEach
    void setUp() {
        adminToken = seeder.ensureAdminToken("admin_del");
    }

    @Test
    void adminSoftDeletesAndRecoversAccountWhileHidingFromCustomer() throws Exception {
        String s = UUID.randomUUID().toString().substring(0, 8);
        String digits = s.replaceAll("[^0-9]", "7") + "44";

        MvcResult reg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "deluser_%s",
                                  "password": "Password123!",
                                  "firstName": "Zayed",
                                  "lastName": "Khan",
                                  "email": "del_%s@example.com",
                                  "phone": "+88014%s",
                                  "nationalId": "NID-D-%s",
                                  "dateOfBirth": "1995-02-12"
                                }
                                """.formatted(s, s, digits, s)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode regData = objectMapper.readTree(reg.getResponse().getContentAsString()).at("/data");
        String customerToken = regData.get("accessToken").asText();
        long customerId = seeder.approveCustomerByUserId(regData.get("userId").asLong());

        MvcResult accRes = mockMvc.perform(post("/api/v1/accounts")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId": %d, "accountTypeCode": "CURRENT", "currency": "BDT"}
                                """.formatted(customerId)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode accData = objectMapper.readTree(accRes.getResponse().getContentAsString()).at("/data");
        long accountId = accData.get("id").asLong();
        String accountNumber = accData.get("accountNumber").asText();

        // Deposit 5,000 BDT before soft delete
        mockMvc.perform(post("/api/v1/transactions/deposit")
                        .header("Authorization", "Bearer " + customerToken)
                        .header("Idempotency-Key", "del-dep-" + s)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"accountNumber": "%s", "amount": 5000.00, "currency": "BDT"}
                                """.formatted(accountNumber)))
                .andExpect(status().isCreated());

        // Customer cannot soft-delete, view deleted archive, or recover
        mockMvc.perform(delete("/api/v1/accounts/" + accountId)
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/accounts/deleted")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/accounts/" + accountId + "/recover")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        // Admin soft-deletes the account with reason
        mockMvc.perform(delete("/api/v1/accounts/" + accountId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\": \"Compliance archive review\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deleted").value(true))
                .andExpect(jsonPath("$.data.deletionReason").value("Compliance archive review"));

        // Customer no longer sees the deleted account in list, detail, balance, statement, or transactions
        mockMvc.perform(get("/api/v1/accounts?mineOnly=true")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(0));

        mockMvc.perform(get("/api/v1/accounts/" + accountId)
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/accounts/" + accountId + "/balance")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/accounts/" + accountId + "/statement")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/v1/transactions/withdrawal")
                        .header("Authorization", "Bearer " + customerToken)
                        .header("Idempotency-Key", "del-wd-" + s)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"accountNumber": "%s", "amount": 100.00, "currency": "BDT"}
                                """.formatted(accountNumber)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("ACCOUNT_DELETED"));

        // Admin sees it in /accounts/deleted with preserved balance
        mockMvc.perform(get("/api/v1/accounts/deleted")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[?(@.id == " + accountId + ")].balance").value(5000.00));

        // Admin recovers the account
        mockMvc.perform(post("/api/v1/accounts/" + accountId + "/recover")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deleted").value(false))
                .andExpect(jsonPath("$.data.balance").value(5000.00));

        // Customer sees the account again and can withdraw from it
        mockMvc.perform(get("/api/v1/accounts?mineOnly=true")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(1));

        mockMvc.perform(post("/api/v1/transactions/withdrawal")
                        .header("Authorization", "Bearer " + customerToken)
                        .header("Idempotency-Key", "rec-wd-" + s)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"accountNumber": "%s", "amount": 1000.00, "currency": "BDT"}
                                """.formatted(accountNumber)))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/accounts/" + accountId + "/balance")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.storedBalance").value(4000.00))
                .andExpect(jsonPath("$.data.reconciled").value(true));
    }
}
