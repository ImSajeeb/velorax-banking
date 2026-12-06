package com.velorax.security;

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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthAndSecurityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private TestDataSeeder seeder;

    private String adminToken;

    @BeforeEach
    void setUp() {
        adminToken = seeder.ensureAdminToken("admin_sec");
    }

    @Test
    void registerLoginApprovalAccountRequestSuspensionAndOwnershipBoundaries() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String registerPayload = """
                {
                  "username": "alice_%s",
                  "password": "Password123!",
                  "firstName": "Alice",
                  "lastName": "Rahman",
                  "email": "alice_%s@example.com",
                  "phone": "+88017%s",
                  "nationalId": "NID-%s",
                  "dateOfBirth": "1996-05-14",
                  "address": "Dhaka, Bangladesh"
                }
                """.formatted(suffix, suffix, suffix.replaceAll("[^0-9]", "1") + "99", suffix);

        MvcResult regResult = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
                .andReturn();

        JsonNode regJson = objectMapper.readTree(regResult.getResponse().getContentAsString());
        String aliceToken = regJson.at("/data/accessToken").asText();

        // Duplicate registration fails with 409 Conflict
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerPayload))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("USERNAME_EXISTS"));

        // Login returns valid JWT
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "alice_%s", "password": "Password123!"}
                                """.formatted(suffix)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty());

        // Unauthenticated access returns 401
        mockMvc.perform(get("/api/v1/customers"))
                .andExpect(status().isUnauthorized());

        // Customer cannot list all customers or view monthly admin reports (403)
        mockMvc.perform(get("/api/v1/customers")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/reports/monthly-summary")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isForbidden());

        // Unapproved customer cannot submit an account request until Admin approves their profile
        mockMvc.perform(post("/api/v1/account-requests")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"accountTypeCode": "SAVINGS", "currency": "BDT"}
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("CUSTOMER_NOT_ACTIVE"));

        MvcResult aliceProfileRes = mockMvc.perform(get("/api/v1/customers/me")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("INACTIVE"))
                .andReturn();
        long aliceCustomerId = objectMapper.readTree(aliceProfileRes.getResponse().getContentAsString())
                .at("/data/id").asLong();

        mockMvc.perform(patch("/api/v1/customers/" + aliceCustomerId + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"ACTIVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ACTIVE"));

        // Even after approval, customer cannot directly create an account (403); must go through /account-requests
        mockMvc.perform(post("/api/v1/accounts")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountTypeCode\": \"SAVINGS\", \"currency\": \"BDT\"}"))
                .andExpect(status().isForbidden());

        // Alice submits an account request, cannot self-approve, and Admin approves it
        MvcResult reqRes = mockMvc.perform(post("/api/v1/account-requests")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountTypeCode\": \"SAVINGS\", \"currency\": \"BDT\", \"note\": \"My savings\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andReturn();
        long requestId = objectMapper.readTree(reqRes.getResponse().getContentAsString()).at("/data/id").asLong();

        mockMvc.perform(post("/api/v1/account-requests/" + requestId + "/approve")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isForbidden());

        MvcResult approveRes = mockMvc.perform(post("/api/v1/account-requests/" + requestId + "/approve")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reviewNote\": \"Approved\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"))
                .andExpect(jsonPath("$.data.createdAccountNumber").isNotEmpty())
                .andReturn();

        long aliceAccountId = objectMapper.readTree(approveRes.getResponse().getContentAsString())
                .at("/data/createdAccountId").asLong();
        String aliceAccountNum = objectMapper.readTree(approveRes.getResponse().getContentAsString())
                .at("/data/createdAccountNumber").asText();

        // Register Bob and verify Bob cannot view or withdraw from Alice's account
        String bobSuffix = UUID.randomUUID().toString().substring(0, 8);
        MvcResult bobReg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "bob_%s",
                                  "password": "Password123!",
                                  "firstName": "Bob",
                                  "lastName": "Karim",
                                  "email": "bob_%s@example.com",
                                  "phone": "+88018%s",
                                  "nationalId": "NID-B-%s",
                                  "dateOfBirth": "1994-03-20"
                                }
                                """.formatted(bobSuffix, bobSuffix, bobSuffix.replaceAll("[^0-9]", "2") + "88", bobSuffix)))
                .andExpect(status().isCreated())
                .andReturn();
        String bobToken = objectMapper.readTree(bobReg.getResponse().getContentAsString())
                .at("/data/accessToken").asText();
        long bobUserId = objectMapper.readTree(bobReg.getResponse().getContentAsString())
                .at("/data/userId").asLong();
        long bobCustomerId = seeder.approveCustomerByUserId(bobUserId);

        mockMvc.perform(get("/api/v1/accounts/" + aliceAccountId)
                        .header("Authorization", "Bearer " + bobToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/transactions/withdrawal")
                        .header("Authorization", "Bearer " + bobToken)
                        .header("Idempotency-Key", "bob-steal-" + bobSuffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"accountNumber": "%s", "amount": 100.00, "currency": "BDT"}
                                """.formatted(aliceAccountNum)))
                .andExpect(status().isForbidden());

        // Customer cannot freeze an account; Admin can
        mockMvc.perform(patch("/api/v1/accounts/" + aliceAccountId + "/status")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"FROZEN\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/v1/accounts/" + aliceAccountId + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"FROZEN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("FROZEN"));

        // Admin opens Bob's account directly, then verify Admin cannot transfer out of Alice's account
        MvcResult bobAccRes = mockMvc.perform(post("/api/v1/accounts")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId": %d, "accountTypeCode": "CURRENT", "currency": "BDT"}
                                """.formatted(bobCustomerId)))
                .andExpect(status().isCreated())
                .andReturn();
        String bobAccountNum = objectMapper.readTree(bobAccRes.getResponse().getContentAsString())
                .at("/data/accountNumber").asText();

        mockMvc.perform(post("/api/v1/transactions/transfer")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("Idempotency-Key", "admin-tr-blocked-" + bobSuffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fromAccount": "%s", "toAccount": "%s", "amount": 50.00, "currency": "BDT"}
                                """.formatted(aliceAccountNum, bobAccountNum)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));

        // Admin suspends Alice with a written reason, and Alice sees it on /customers/me
        mockMvc.perform(patch("/api/v1/customers/" + aliceCustomerId + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"SUSPENDED\", \"reason\": \"Pending KYC document check\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SUSPENDED"))
                .andExpect(jsonPath("$.data.suspensionReason").value("Pending KYC document check"));

        mockMvc.perform(get("/api/v1/customers/me")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SUSPENDED"))
                .andExpect(jsonPath("$.data.suspensionReason").value("Pending KYC document check"))
                .andExpect(jsonPath("$.data.suspendedAt").isNotEmpty());

        assertThat(aliceToken).isNotBlank();
    }
}
