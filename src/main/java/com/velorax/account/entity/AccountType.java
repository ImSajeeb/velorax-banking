package com.velorax.account.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;

/**
 * Product definition for bank accounts (e.g., SAVINGS, CURRENT).
 */
@Entity
@Table(name = "account_types")
public class AccountType {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 30)
    private String code;

    @Column(nullable = false, length = 80)
    private String name;

    @Column(name = "min_balance", nullable = false, precision = 19, scale = 4)
    private BigDecimal minBalance = BigDecimal.ZERO;

    @Column(name = "daily_withdrawal_limit", precision = 19, scale = 4)
    private BigDecimal dailyWithdrawalLimit;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    protected AccountType() {
    }

    public AccountType(String code, String name, BigDecimal minBalance, BigDecimal dailyWithdrawalLimit, boolean active) {
        this.code = code;
        this.name = name;
        this.minBalance = minBalance;
        this.dailyWithdrawalLimit = dailyWithdrawalLimit;
        this.active = active;
    }

    public Long getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public BigDecimal getMinBalance() {
        return minBalance;
    }

    public BigDecimal getDailyWithdrawalLimit() {
        return dailyWithdrawalLimit;
    }

    public boolean isActive() {
        return active;
    }
}
