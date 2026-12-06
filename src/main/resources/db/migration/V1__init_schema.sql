-- VeloraX Core Banking Schema (MySQL 8)

CREATE TABLE users (
    id            BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    username      VARCHAR(50)  NOT NULL,
    email         VARCHAR(150) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    status        VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    created_at    DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at    DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT chk_users_status CHECK (status IN ('ACTIVE', 'LOCKED', 'DISABLED')),
    CONSTRAINT uq_users_username UNIQUE (username),
    CONSTRAINT uq_users_email UNIQUE (email)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE roles (
    id   BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(50) NOT NULL,
    CONSTRAINT uq_roles_name UNIQUE (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE user_roles (
    user_id BIGINT UNSIGNED NOT NULL,
    role_id BIGINT UNSIGNED NOT NULL,
    PRIMARY KEY (user_id, role_id),
    CONSTRAINT fk_user_roles_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_user_roles_role FOREIGN KEY (role_id) REFERENCES roles (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE customers (
    id            BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    user_id       BIGINT UNSIGNED NULL,
    customer_code VARCHAR(20)  NOT NULL,
    first_name    VARCHAR(80)  NOT NULL,
    last_name     VARCHAR(80)  NOT NULL,
    email         VARCHAR(150) NOT NULL,
    phone         VARCHAR(25)  NOT NULL,
    national_id   VARCHAR(50)  NOT NULL,
    date_of_birth DATE         NOT NULL,
    address       VARCHAR(255) NULL,
    status        VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    created_at    DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at    DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT chk_customers_status CHECK (status IN ('ACTIVE', 'INACTIVE', 'SUSPENDED')),
    CONSTRAINT uq_customers_user UNIQUE (user_id),
    CONSTRAINT uq_customers_code UNIQUE (customer_code),
    CONSTRAINT uq_customers_email UNIQUE (email),
    CONSTRAINT uq_customers_phone UNIQUE (phone),
    CONSTRAINT uq_customers_national_id UNIQUE (national_id),
    CONSTRAINT fk_customers_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE SET NULL,
    INDEX idx_customers_name (last_name, first_name),
    INDEX idx_customers_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE account_types (
    id                     BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    code                   VARCHAR(30)   NOT NULL,
    name                   VARCHAR(80)   NOT NULL,
    min_balance            DECIMAL(19,4) NOT NULL DEFAULT 0.0000,
    daily_withdrawal_limit DECIMAL(19,4) NULL,
    is_active              BOOLEAN       NOT NULL DEFAULT TRUE,
    CONSTRAINT uq_account_types_code UNIQUE (code),
    CONSTRAINT chk_account_types_min_balance CHECK (min_balance >= 0.0000)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE ledger_accounts (
    id               BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    code             VARCHAR(50)  NOT NULL,
    name             VARCHAR(120) NOT NULL,
    account_category VARCHAR(20)  NOT NULL,
    normal_balance   VARCHAR(10)  NOT NULL,
    is_system        BOOLEAN      NOT NULL DEFAULT FALSE,
    currency         CHAR(3)      NOT NULL DEFAULT 'BDT',
    created_at       DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT chk_ledger_accounts_category CHECK (account_category IN ('ASSET', 'LIABILITY', 'EQUITY', 'REVENUE', 'EXPENSE')),
    CONSTRAINT chk_ledger_accounts_normal CHECK (normal_balance IN ('DEBIT', 'CREDIT')),
    CONSTRAINT uq_ledger_accounts_code UNIQUE (code),
    INDEX idx_ledger_accounts_category (account_category)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE accounts (
    id                BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    account_number    VARCHAR(20)   NOT NULL,
    customer_id       BIGINT UNSIGNED NOT NULL,
    account_type_id   BIGINT UNSIGNED NOT NULL,
    ledger_account_id BIGINT UNSIGNED NOT NULL,
    currency          CHAR(3)       NOT NULL DEFAULT 'BDT',
    balance           DECIMAL(19,4) NOT NULL DEFAULT 0.0000,
    status            VARCHAR(20)   NOT NULL DEFAULT 'ACTIVE',
    version           BIGINT        NOT NULL DEFAULT 0,
    opened_at         DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    closed_at         DATETIME(6)   NULL,
    created_at        DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at        DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT chk_accounts_status CHECK (status IN ('ACTIVE', 'FROZEN', 'CLOSED')),
    CONSTRAINT uq_accounts_number UNIQUE (account_number),
    CONSTRAINT uq_accounts_ledger_account UNIQUE (ledger_account_id),
    CONSTRAINT chk_accounts_balance CHECK (balance >= 0.0000),
    CONSTRAINT fk_accounts_customer FOREIGN KEY (customer_id) REFERENCES customers (id) ON DELETE RESTRICT,
    CONSTRAINT fk_accounts_type FOREIGN KEY (account_type_id) REFERENCES account_types (id) ON DELETE RESTRICT,
    CONSTRAINT fk_accounts_ledger FOREIGN KEY (ledger_account_id) REFERENCES ledger_accounts (id) ON DELETE RESTRICT,
    INDEX idx_accounts_customer (customer_id),
    INDEX idx_accounts_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE transactions (
    id                      BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    reference               VARCHAR(36)   NOT NULL,
    type                    VARCHAR(20)   NOT NULL,
    status                  VARCHAR(20)   NOT NULL DEFAULT 'PENDING',
    source_account_id       BIGINT UNSIGNED NULL,
    destination_account_id  BIGINT UNSIGNED NULL,
    amount                  DECIMAL(19,4) NOT NULL,
    currency                CHAR(3)       NOT NULL DEFAULT 'BDT',
    description             VARCHAR(255)  NULL,
    reversed_transaction_id BIGINT UNSIGNED NULL,
    initiated_by_user_id    BIGINT UNSIGNED NULL,
    posted_at               DATETIME(6)   NULL,
    created_at              DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT chk_transactions_type CHECK (type IN ('DEPOSIT', 'WITHDRAWAL', 'TRANSFER', 'REVERSAL')),
    CONSTRAINT chk_transactions_status CHECK (status IN ('PENDING', 'POSTED', 'FAILED', 'REVERSED')),
    CONSTRAINT uq_transactions_reference UNIQUE (reference),
    CONSTRAINT chk_transactions_amount CHECK (amount > 0.0000),
    CONSTRAINT chk_transactions_distinct_accounts CHECK (
        source_account_id IS NULL
        OR destination_account_id IS NULL
        OR source_account_id <> destination_account_id
    ),
    CONSTRAINT fk_transactions_source FOREIGN KEY (source_account_id) REFERENCES accounts (id) ON DELETE RESTRICT,
    CONSTRAINT fk_transactions_dest FOREIGN KEY (destination_account_id) REFERENCES accounts (id) ON DELETE RESTRICT,
    CONSTRAINT fk_transactions_reversed FOREIGN KEY (reversed_transaction_id) REFERENCES transactions (id) ON DELETE RESTRICT,
    CONSTRAINT fk_transactions_user FOREIGN KEY (initiated_by_user_id) REFERENCES users (id) ON DELETE SET NULL,
    INDEX idx_transactions_source_created (source_account_id, created_at),
    INDEX idx_transactions_dest_created (destination_account_id, created_at),
    INDEX idx_transactions_type_status_created (type, status, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE ledger_entries (
    id                BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    transaction_id    BIGINT UNSIGNED NOT NULL,
    ledger_account_id BIGINT UNSIGNED NOT NULL,
    entry_type        VARCHAR(10)   NOT NULL,
    amount            DECIMAL(19,4) NOT NULL,
    currency          CHAR(3)       NOT NULL DEFAULT 'BDT',
    description       VARCHAR(255)  NULL,
    created_at        DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT chk_ledger_entries_type CHECK (entry_type IN ('DEBIT', 'CREDIT')),
    CONSTRAINT chk_ledger_entries_amount CHECK (amount > 0.0000),
    CONSTRAINT fk_ledger_entries_tx FOREIGN KEY (transaction_id) REFERENCES transactions (id) ON DELETE RESTRICT,
    CONSTRAINT fk_ledger_entries_account FOREIGN KEY (ledger_account_id) REFERENCES ledger_accounts (id) ON DELETE RESTRICT,
    INDEX idx_ledger_entries_tx (transaction_id),
    INDEX idx_ledger_entries_account_created (ledger_account_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE idempotency_keys (
    id              BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    idempotency_key VARCHAR(128) NOT NULL,
    user_id         BIGINT UNSIGNED NOT NULL,
    endpoint        VARCHAR(100) NOT NULL,
    request_hash    CHAR(64)     NOT NULL,
    status          VARCHAR(20)  NOT NULL DEFAULT 'IN_PROGRESS',
    response_status INT          NULL,
    response_body   JSON         NULL,
    transaction_id  BIGINT UNSIGNED NULL,
    expires_at      DATETIME(6)  NOT NULL,
    created_at      DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT chk_idempotency_status CHECK (status IN ('IN_PROGRESS', 'COMPLETED', 'FAILED')),
    CONSTRAINT uq_idempotency_user_key_endpoint UNIQUE (user_id, idempotency_key, endpoint),
    CONSTRAINT fk_idempotency_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_idempotency_tx FOREIGN KEY (transaction_id) REFERENCES transactions (id) ON DELETE SET NULL,
    INDEX idx_idempotency_expires (expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE audit_logs (
    id            BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    actor_user_id BIGINT UNSIGNED NULL,
    action        VARCHAR(80)  NOT NULL,
    entity_type   VARCHAR(60)  NOT NULL,
    entity_id     VARCHAR(64)  NOT NULL,
    details       JSON         NULL,
    ip_address    VARCHAR(45)  NULL,
    created_at    DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_audit_logs_actor FOREIGN KEY (actor_user_id) REFERENCES users (id) ON DELETE SET NULL,
    INDEX idx_audit_logs_entity (entity_type, entity_id),
    INDEX idx_audit_logs_actor_created (actor_user_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
