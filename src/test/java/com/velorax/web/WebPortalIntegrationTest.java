package com.velorax.web;

import com.velorax.support.TestDataSeeder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WebPortalIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TestDataSeeder seeder;

    @BeforeEach
    void setUp() {
        seeder.seedReferenceData();
    }

    @Test
    void allSeparatedClientAndAdminPortalPagesRenderCleanly() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));

        mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Sign in to VeloraX")));

        mockMvc.perform(get("/register"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Create Customer Account")));

        // Client Banking Portal pages
        mockMvc.perform(get("/dashboard"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("CLIENT PORTAL")))
                .andExpect(content().string(containsString("My Total Balance")));

        mockMvc.perform(get("/accounts"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Request a New Bank Account")));

        mockMvc.perform(get("/transactions"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Deposit, Withdraw")));

        mockMvc.perform(get("/statements"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Generate Account Statement")));

        mockMvc.perform(get("/profile"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Customer Profile")));

        // Admin Operations Portal pages
        mockMvc.perform(get("/admin"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("ADMIN PORTAL")))
                .andExpect(content().string(containsString("Administrator Role Required")));

        mockMvc.perform(get("/admin/customers"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Account Approval")));

        mockMvc.perform(get("/admin/accounts"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Deleted Archive")));

        mockMvc.perform(get("/admin/transactions"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("All Transactions")));

        mockMvc.perform(get("/admin/reports"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Monthly Summary")));

        mockMvc.perform(get("/css/velorax.css")).andExpect(status().isOk());
        mockMvc.perform(get("/js/velorax.js")).andExpect(status().isOk());
        mockMvc.perform(get("/favicon.svg")).andExpect(status().isOk());
    }
}
