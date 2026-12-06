-- Add customer suspension metadata and account opening approval requests

ALTER TABLE customers
    ADD COLUMN suspension_reason VARCHAR(255) NULL AFTER status,
    ADD COLUMN suspended_at DATETIME(6) NULL AFTER suspension_reason,
    ADD COLUMN suspended_by_user_id BIGINT UNSIGNED NULL AFTER suspended_at,
    ADD CONSTRAINT fk_customers_suspended_by FOREIGN KEY (suspended_by_user_id) REFERENCES users (id) ON DELETE SET NULL;

CREATE TABLE account_requests (
    id                 BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    customer_id        BIGINT UNSIGNED NOT NULL,
    account_type_code  VARCHAR(30)     NOT NULL,
    currency           CHAR(3)         NOT NULL DEFAULT 'BDT',
    note               VARCHAR(255)    NULL,
    status             VARCHAR(20)     NOT NULL DEFAULT 'PENDING',
    reviewed_by_user_id BIGINT UNSIGNED NULL,
    review_note        VARCHAR(255)    NULL,
    created_account_id BIGINT UNSIGNED NULL,
    reviewed_at        DATETIME(6)     NULL,
    created_at         DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT chk_account_requests_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    CONSTRAINT fk_account_requests_customer FOREIGN KEY (customer_id) REFERENCES customers (id) ON DELETE CASCADE,
    CONSTRAINT fk_account_requests_reviewer FOREIGN KEY (reviewed_by_user_id) REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT fk_account_requests_account FOREIGN KEY (created_account_id) REFERENCES accounts (id) ON DELETE SET NULL,
    INDEX idx_account_requests_customer_created (customer_id, created_at),
    INDEX idx_account_requests_status_created (status, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
