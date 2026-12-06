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

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class IdempotencyAndConcurrencyIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private TestDataSeeder seeder;

    @BeforeEach
    void setUp() {
        seeder.seedReferenceData();
    }

    @Test
    void duplicateIdempotencyKeyReplaysWithoutDoubleCreditAndRejectsDifferentPayload() throws Exception {
        CustomerAccountFixture fixture = registerAndOpenCurrentAccount("idem");

        String depositJson = """
                {"accountNumber": "%s", "amount": 5000.00, "currency": "BDT", "description": "Idempotent deposit"}
                """.formatted(fixture.accountNumber());

        // Missing header rejected with 400
        mockMvc.perform(post("/api/v1/transactions/deposit")
                        .header("Authorization", "Bearer " + fixture.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(depositJson))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("MISSING_HEADER"));

        String key = "idem-key-" + UUID.randomUUID();
        MvcResult first = mockMvc.perform(post("/api/v1/transactions/deposit")
                        .header("Authorization", "Bearer " + fixture.token())
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(depositJson))
                .andExpect(status().isCreated())
                .andReturn();
        String firstRef = objectMapper.readTree(first.getResponse().getContentAsString()).at("/data/reference").asText();

        // Repeated identical request replays same reference without crediting again
        MvcResult second = mockMvc.perform(post("/api/v1/transactions/deposit")
                        .header("Authorization", "Bearer " + fixture.token())
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(depositJson))
                .andExpect(status().isCreated())
                .andReturn();
        String secondRef = objectMapper.readTree(second.getResponse().getContentAsString()).at("/data/reference").asText();
        assertThat(secondRef).isEqualTo(firstRef);

        // Balance must be 5,000, not 10,000
        mockMvc.perform(get("/api/v1/accounts/" + fixture.accountId() + "/balance")
                        .header("Authorization", "Bearer " + fixture.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.storedBalance").value(5000.00));

        // Same key with different amount returns 409 Conflict
        mockMvc.perform(post("/api/v1/transactions/deposit")
                        .header("Authorization", "Bearer " + fixture.token())
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"accountNumber": "%s", "amount": 9000.00, "currency": "BDT"}
                                """.formatted(fixture.accountNumber())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("IDEMPOTENCY_KEY_REUSED"));
    }

    @Test
    void concurrentWithdrawalsAllowOnlyOneSuccessAndNeverGoNegative() throws Exception {
        CustomerAccountFixture fixture = registerAndOpenCurrentAccount("conc");

        // Deposit 10,000 BDT
        mockMvc.perform(post("/api/v1/transactions/deposit")
                        .header("Authorization", "Bearer " + fixture.token())
                        .header("Idempotency-Key", "seed-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"accountNumber": "%s", "amount": 10000.00, "currency": "BDT"}
                                """.formatted(fixture.accountNumber())))
                .andExpect(status().isCreated());

        // Two simultaneous requests each try to withdraw 7,000 BDT
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        List<Callable<Integer>> tasks = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            final int idx = i;
            tasks.add(() -> {
                ready.countDown();
                start.await();
                MvcResult result = mockMvc.perform(post("/api/v1/transactions/withdrawal")
                                .header("Authorization", "Bearer " + fixture.token())
                                .header("Idempotency-Key", "conc-wd-" + idx + "-" + UUID.randomUUID())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {"accountNumber": "%s", "amount": 7000.00, "currency": "BDT"}
                                        """.formatted(fixture.accountNumber())))
                        .andReturn();
                return result.getResponse().getStatus();
            });
        }

        List<Future<Integer>> futures = new ArrayList<>();
        for (Callable<Integer> task : tasks) {
            futures.add(executor.submit(task));
        }
        ready.await();
        start.countDown();

        List<Integer> statuses = new ArrayList<>();
        for (Future<Integer> future : futures) {
            statuses.add(future.get());
        }
        executor.shutdown();

        long createdCount = statuses.stream().filter(s -> s == 201).count();
        long rejectedCount = statuses.stream().filter(s -> s == 422).count();
        assertThat(createdCount).isEqualTo(1);
        assertThat(rejectedCount).isEqualTo(1);

        // Final balance must be 3,000 and reconciled with ledger
        MvcResult balResult = mockMvc.perform(get("/api/v1/accounts/" + fixture.accountId() + "/balance")
                        .header("Authorization", "Bearer " + fixture.token()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode bal = objectMapper.readTree(balResult.getResponse().getContentAsString()).at("/data");
        assertThat(new BigDecimal(bal.get("storedBalance").asText())).isEqualByComparingTo("3000.0000");
        assertThat(new BigDecimal(bal.get("ledgerBalance").asText())).isEqualByComparingTo("3000.0000");
        assertThat(bal.get("reconciled").asBoolean()).isTrue();
    }

    @Test
    void concurrentOpposingTransfersCompleteWithoutDeadlocksAndPreserveTotalBalance() throws Exception {
        CustomerAccountFixture a = registerAndOpenCurrentAccount("dlA");
        CustomerAccountFixture b = registerAndOpenCurrentAccount("dlB");

        mockMvc.perform(post("/api/v1/transactions/deposit")
                        .header("Authorization", "Bearer " + a.token())
                        .header("Idempotency-Key", "seedA-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"accountNumber": "%s", "amount": 10000.00, "currency": "BDT"}
                                """.formatted(a.accountNumber())))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/transactions/deposit")
                        .header("Authorization", "Bearer " + b.token())
                        .header("Idempotency-Key", "seedB-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"accountNumber": "%s", "amount": 10000.00, "currency": "BDT"}
                                """.formatted(b.accountNumber())))
                .andExpect(status().isCreated());

        int pairs = 5;
        ExecutorService executor = Executors.newFixedThreadPool(pairs * 2);
        CountDownLatch ready = new CountDownLatch(pairs * 2);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();

        for (int i = 0; i < pairs; i++) {
            final int idx = i;
            futures.add(executor.submit(() -> {
                ready.countDown();
                start.await();
                return mockMvc.perform(post("/api/v1/transactions/transfer")
                                .header("Authorization", "Bearer " + a.token())
                                .header("Idempotency-Key", "ab-" + idx + "-" + UUID.randomUUID())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {"fromAccount": "%s", "toAccount": "%s", "amount": 500.00, "currency": "BDT"}
                                        """.formatted(a.accountNumber(), b.accountNumber())))
                        .andReturn().getResponse().getStatus();
            }));
            futures.add(executor.submit(() -> {
                ready.countDown();
                start.await();
                return mockMvc.perform(post("/api/v1/transactions/transfer")
                                .header("Authorization", "Bearer " + b.token())
                                .header("Idempotency-Key", "ba-" + idx + "-" + UUID.randomUUID())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {"fromAccount": "%s", "toAccount": "%s", "amount": 500.00, "currency": "BDT"}
                                        """.formatted(b.accountNumber(), a.accountNumber())))
                        .andReturn().getResponse().getStatus();
            }));
        }

        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
        start.countDown();

        for (Future<Integer> future : futures) {
            assertThat(future.get(15, TimeUnit.SECONDS)).isEqualTo(201);
        }
        executor.shutdown();

        BigDecimal balA = fetchStoredBalance(a);
        BigDecimal balB = fetchStoredBalance(b);
        assertThat(balA.add(balB)).isEqualByComparingTo("20000.0000");
        assertThat(balA).isEqualByComparingTo("10000.0000");
        assertThat(balB).isEqualByComparingTo("10000.0000");
    }

    private BigDecimal fetchStoredBalance(CustomerAccountFixture fixture) throws Exception {
        MvcResult res = mockMvc.perform(get("/api/v1/accounts/" + fixture.accountId() + "/balance")
                        .header("Authorization", "Bearer " + fixture.token()))
                .andExpect(status().isOk())
                .andReturn();
        return new BigDecimal(objectMapper.readTree(res.getResponse().getContentAsString())
                .at("/data/storedBalance").asText());
    }

    private CustomerAccountFixture registerAndOpenCurrentAccount(String prefix) throws Exception {
        String s = UUID.randomUUID().toString().substring(0, 8);
        String digits = s.replaceAll("[^0-9]", "5") + "77";
        MvcResult reg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "%s_%s",
                                  "password": "Password123!",
                                  "firstName": "User",
                                  "lastName": "%s",
                                  "email": "%s_%s@example.com",
                                  "phone": "+88019%s",
                                  "nationalId": "NID-%s-%s",
                                  "dateOfBirth": "1993-07-01"
                                }
                                """.formatted(prefix, s, prefix, prefix, s, digits, prefix, s)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode regData = objectMapper.readTree(reg.getResponse().getContentAsString()).at("/data");
        String token = regData.get("accessToken").asText();
        long customerId = seeder.approveCustomerByUserId(regData.get("userId").asLong());
        String adminToken = seeder.ensureAdminToken("admin_conc");

        MvcResult acc = mockMvc.perform(post("/api/v1/accounts")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId": %d, "accountTypeCode": "CURRENT", "currency": "BDT"}
                                """.formatted(customerId)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode data = objectMapper.readTree(acc.getResponse().getContentAsString()).at("/data");
        return new CustomerAccountFixture(token, data.get("id").asLong(), data.get("accountNumber").asText());
    }

    private record CustomerAccountFixture(String token, long accountId, String accountNumber) {
    }
}
