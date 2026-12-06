-- Immutability triggers, SQL functions, and stored procedures for VeloraX

DELIMITER $$

CREATE TRIGGER trg_ledger_entries_prevent_update
BEFORE UPDATE ON ledger_entries
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = 'Posted ledger entries are immutable and cannot be updated.';
END$$

CREATE TRIGGER trg_ledger_entries_prevent_delete
BEFORE DELETE ON ledger_entries
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = 'Posted ledger entries are immutable and cannot be deleted.';
END$$

CREATE FUNCTION fn_calculate_account_balance(p_account_id BIGINT UNSIGNED)
RETURNS DECIMAL(19,4)
READS SQL DATA
BEGIN
    DECLARE v_ledger_account_id BIGINT UNSIGNED;
    DECLARE v_balance DECIMAL(19,4);

    SELECT ledger_account_id
      INTO v_ledger_account_id
      FROM accounts
     WHERE id = p_account_id;

    IF v_ledger_account_id IS NULL THEN
        RETURN 0.0000;
    END IF;

    SELECT COALESCE(SUM(
        CASE
            WHEN le.entry_type = 'CREDIT' THEN le.amount
            ELSE -le.amount
        END
    ), 0.0000)
      INTO v_balance
      FROM ledger_entries le
      JOIN transactions t ON t.id = le.transaction_id
     WHERE le.ledger_account_id = v_ledger_account_id
       AND t.status IN ('POSTED', 'REVERSED');

    RETURN v_balance;
END$$

CREATE FUNCTION fn_get_total_deposits(
    p_account_id BIGINT UNSIGNED,
    p_start DATETIME(6),
    p_end DATETIME(6)
)
RETURNS DECIMAL(19,4)
READS SQL DATA
BEGIN
    DECLARE v_total DECIMAL(19,4);

    SELECT COALESCE(SUM(t.amount), 0.0000)
      INTO v_total
      FROM transactions t
     WHERE t.destination_account_id = p_account_id
       AND t.type = 'DEPOSIT'
       AND t.status = 'POSTED'
       AND t.created_at BETWEEN p_start AND p_end;

    RETURN v_total;
END$$

CREATE FUNCTION fn_get_total_withdrawals(
    p_account_id BIGINT UNSIGNED,
    p_start DATETIME(6),
    p_end DATETIME(6)
)
RETURNS DECIMAL(19,4)
READS SQL DATA
BEGIN
    DECLARE v_total DECIMAL(19,4);

    SELECT COALESCE(SUM(t.amount), 0.0000)
      INTO v_total
      FROM transactions t
     WHERE t.source_account_id = p_account_id
       AND t.type = 'WITHDRAWAL'
       AND t.status = 'POSTED'
       AND t.created_at BETWEEN p_start AND p_end;

    RETURN v_total;
END$$

CREATE PROCEDURE sp_generate_account_statement(
    IN p_account_id BIGINT UNSIGNED,
    IN p_start DATETIME(6),
    IN p_end DATETIME(6)
)
BEGIN
    DECLARE v_ledger_account_id BIGINT UNSIGNED;
    DECLARE v_opening_balance DECIMAL(19,4) DEFAULT 0.0000;

    SELECT ledger_account_id
      INTO v_ledger_account_id
      FROM accounts
     WHERE id = p_account_id;

    SELECT COALESCE(SUM(
        CASE
            WHEN le.entry_type = 'CREDIT' THEN le.amount
            ELSE -le.amount
        END
    ), 0.0000)
      INTO v_opening_balance
      FROM ledger_entries le
      JOIN transactions t ON t.id = le.transaction_id
     WHERE le.ledger_account_id = v_ledger_account_id
       AND t.status IN ('POSTED', 'REVERSED')
       AND le.created_at < p_start;

    SELECT
        le.created_at                                                   AS entry_date,
        t.reference                                                     AS transaction_reference,
        t.type                                                          AS transaction_type,
        COALESCE(le.description, t.description, t.type)                 AS description,
        CASE WHEN le.entry_type = 'DEBIT'  THEN le.amount ELSE 0.0000 END AS debit,
        CASE WHEN le.entry_type = 'CREDIT' THEN le.amount ELSE 0.0000 END AS credit,
        v_opening_balance + SUM(
            CASE
                WHEN le.entry_type = 'CREDIT' THEN le.amount
                ELSE -le.amount
            END
        ) OVER (ORDER BY le.created_at ASC, le.id ASC)                  AS running_balance,
        v_opening_balance                                               AS opening_balance
    FROM ledger_entries le
    JOIN transactions t ON t.id = le.transaction_id
    WHERE le.ledger_account_id = v_ledger_account_id
      AND t.status IN ('POSTED', 'REVERSED')
      AND le.created_at BETWEEN p_start AND p_end
    ORDER BY le.created_at ASC, le.id ASC;
END$$

CREATE PROCEDURE sp_get_monthly_transaction_summary(
    IN p_year INT,
    IN p_month INT
)
BEGIN
    SELECT
        t.type                          AS transaction_type,
        t.status                        AS transaction_status,
        COUNT(*)                        AS transaction_count,
        COALESCE(SUM(t.amount), 0.0000) AS total_amount
    FROM transactions t
    WHERE YEAR(t.created_at) = p_year
      AND MONTH(t.created_at) = p_month
    GROUP BY t.type, t.status
    ORDER BY t.type, t.status;
END$$

CREATE PROCEDURE sp_get_customer_account_summary(
    IN p_customer_id BIGINT UNSIGNED
)
BEGIN
    SELECT
        a.id                                          AS account_id,
        a.account_number                              AS account_number,
        at.code                                       AS account_type_code,
        at.name                                       AS account_type_name,
        a.currency                                    AS currency,
        a.status                                      AS status,
        a.balance                                     AS stored_balance,
        fn_calculate_account_balance(a.id)            AS ledger_balance,
        a.balance - fn_calculate_account_balance(a.id) AS discrepancy,
        a.opened_at                                   AS opened_at
    FROM accounts a
    JOIN account_types at ON at.id = a.account_type_id
    WHERE a.customer_id = p_customer_id
    ORDER BY a.id ASC;
END$$

DELIMITER ;
