-- Reference seed data for VeloraX

INSERT INTO roles (name)
VALUES ('ROLE_ADMIN'),
       ('ROLE_CUSTOMER');

INSERT INTO account_types (code, name, min_balance, daily_withdrawal_limit, is_active)
VALUES ('SAVINGS', 'Savings Account', 500.0000, 100000.0000, TRUE),
       ('CURRENT', 'Current Account', 0.0000, 500000.0000, TRUE);

INSERT INTO ledger_accounts (code, name, account_category, normal_balance, is_system, currency)
VALUES ('1000-CASH-SETTLEMENT', 'Cash and Settlement Vault', 'ASSET', 'DEBIT', TRUE, 'BDT');
