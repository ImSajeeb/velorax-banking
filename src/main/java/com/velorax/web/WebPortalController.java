package com.velorax.web;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Serves the separated Client Banking Portal and Admin Operations Portal Thymeleaf views.
 */
@Controller
public class WebPortalController {

    @GetMapping("/")
    public String home() {
        return "redirect:/login";
    }

    @GetMapping("/login")
    public String login() {
        return "auth/login";
    }

    @GetMapping("/register")
    public String register() {
        return "auth/register";
    }

    // --- Client Banking Portal ---

    @GetMapping("/dashboard")
    public String dashboard(Model model) {
        model.addAttribute("portalMode", "client");
        model.addAttribute("activePage", "dashboard");
        model.addAttribute("pageTitle", "Client Dashboard");
        return "portal/dashboard";
    }

    @GetMapping("/accounts")
    public String accounts(Model model) {
        model.addAttribute("portalMode", "client");
        model.addAttribute("activePage", "accounts");
        model.addAttribute("pageTitle", "My Bank Accounts");
        return "portal/accounts";
    }

    @GetMapping("/transactions")
    public String transactions(Model model) {
        model.addAttribute("portalMode", "client");
        model.addAttribute("activePage", "transactions");
        model.addAttribute("pageTitle", "Payments & Transfers");
        return "portal/transactions";
    }

    @GetMapping("/statements")
    public String statements(Model model) {
        model.addAttribute("portalMode", "client");
        model.addAttribute("activePage", "statements");
        model.addAttribute("pageTitle", "My Statements");
        return "portal/statements";
    }

    @GetMapping("/profile")
    public String profile(Model model) {
        model.addAttribute("portalMode", "client");
        model.addAttribute("activePage", "profile");
        model.addAttribute("pageTitle", "My Profile");
        return "portal/profile";
    }

    // --- Admin Operations Portal ---

    @GetMapping("/admin")
    public String adminOverview(Model model) {
        model.addAttribute("portalMode", "admin");
        model.addAttribute("activePage", "admin-overview");
        model.addAttribute("pageTitle", "Admin Operations Overview");
        return "admin/overview";
    }

    @GetMapping("/admin/customers")
    public String adminCustomers(Model model) {
        model.addAttribute("portalMode", "admin");
        model.addAttribute("activePage", "admin-customers");
        model.addAttribute("pageTitle", "Customer Management (KYC)");
        return "admin/customers";
    }

    @GetMapping("/admin/accounts")
    public String adminAccounts(Model model) {
        model.addAttribute("portalMode", "admin");
        model.addAttribute("activePage", "admin-accounts");
        model.addAttribute("pageTitle", "Bank Account Administration");
        return "admin/accounts";
    }

    @GetMapping("/admin/transactions")
    public String adminTransactions(Model model) {
        model.addAttribute("portalMode", "admin");
        model.addAttribute("activePage", "admin-transactions");
        model.addAttribute("pageTitle", "Transaction Monitoring & Reversals");
        return "admin/transactions";
    }

    @GetMapping("/admin/reports")
    public String adminReports(Model model) {
        model.addAttribute("portalMode", "admin");
        model.addAttribute("activePage", "admin-reports");
        model.addAttribute("pageTitle", "Financial Reports & Audit Trail");
        return "admin/reports";
    }
}
