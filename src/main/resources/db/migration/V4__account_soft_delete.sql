-- Add soft-delete and recovery metadata columns to bank accounts
ALTER TABLE accounts
    ADD COLUMN deleted_at DATETIME(6) NULL AFTER closed_at,
    ADD COLUMN deleted_by_user_id BIGINT UNSIGNED NULL AFTER deleted_at,
    ADD COLUMN deletion_reason VARCHAR(255) NULL AFTER deleted_by_user_id,
    ADD CONSTRAINT fk_accounts_deleted_by FOREIGN KEY (deleted_by_user_id) REFERENCES users (id) ON DELETE SET NULL,
    ADD INDEX idx_accounts_deleted_at (deleted_at);
