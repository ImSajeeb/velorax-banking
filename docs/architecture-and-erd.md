# VeloraX – System Architecture & Database Design

## 1. Layered Modular Monolith Architecture

```mermaid
flowchart TD
    Client["Clients (Swagger UI / Postman / External Apps)"] --> Security["Spring Security + JWT Filter"]
    Security --> Controllers["REST Controllers (/api/v1/*)"]
    Controllers --> Services["Domain Services (@Transactional, Pessimistic Locking, Idempotency)"]
    Services --> Repos["Spring Data JPA & Stored Procedure JDBC Repositories"]
    Repos --> DB[("MySQL 8 Database (Tables, Constraints, Triggers, Routines)")]
```

## 2. Entity-Relationship Diagram (ERD)

```mermaid
erDiagram
    USERS ||--o{ USER_ROLES : "assigned"
    ROLES ||--o{ USER_ROLES : "granted"
    USERS ||--o| CUSTOMERS : "owns profile"
    USERS ||--o{ IDEMPOTENCY_KEYS : "initiates"
    USERS ||--o{ AUDIT_LOGS : "performs"
    USERS ||--o{ TRANSACTIONS : "initiates"

    CUSTOMERS ||--o{ ACCOUNTS : "holds"
    ACCOUNT_TYPES ||--o{ ACCOUNTS : "classifies"
    LEDGER_ACCOUNTS ||--|| ACCOUNTS : "backs"

    ACCOUNTS ||--o{ TRANSACTIONS : "source_account"
    ACCOUNTS ||--o{ TRANSACTIONS : "destination_account"
    TRANSACTIONS ||--o| TRANSACTIONS : "reversed_transaction"
    TRANSACTIONS ||--|{ LEDGER_ENTRIES : "produces"
    LEDGER_ACCOUNTS ||--|{ LEDGER_ENTRIES : "records"
```

## 3. Double-Entry Accounting Rules

1. **Deposit (`DEPOSIT`)**:
   - `DEBIT` `1000-CASH-SETTLEMENT` (Asset increases)
   - `CREDIT` `2000-CUST-<accountNumber>` (Customer deposit liability increases)
2. **Withdrawal (`WITHDRAWAL`)**:
   - `DEBIT` `2000-CUST-<accountNumber>` (Customer deposit liability decreases)
   - `CREDIT` `1000-CASH-SETTLEMENT` (Asset decreases)
3. **Transfer (`TRANSFER`)**:
   - `DEBIT` `2000-CUST-<sourceAccount>` (Sender liability decreases)
   - `CREDIT` `2000-CUST-<destinationAccount>` (Recipient liability increases)
4. **Reversal (`REVERSAL`)**:
   - Posts equal and opposite ledger lines referencing a new `REVERSAL` transaction while marking the original transaction `REVERSED`. Posted `ledger_entries` rows are never updated or deleted.

## 4. Concurrency & Idempotency Flow

1. Client sends `Idempotency-Key` header on `POST /transactions/{deposit|withdrawal|transfer}`.
2. `IdempotencyService` reserves `(user_id, idempotency_key, endpoint)` with SHA-256 request hash in a `REQUIRES_NEW` transaction:
   - Completed & matching hash -> replays stored JSON response without re-executing.
   - Mismatched hash -> returns `409 CONFLICT` (`IDEMPOTENCY_KEY_REUSED`).
   - Concurrent `IN_PROGRESS` -> returns `409 CONFLICT` (`IDEMPOTENCY_IN_PROGRESS`).
3. Financial transaction runs inside a single ACID boundary:
   - Acquires `PESSIMISTIC_WRITE` (`SELECT ... FOR UPDATE`) locks on accounts in ascending `id` order.
   - Validates account status, customer status, currency, available funds, minimum balance, and daily withdrawal limit.
   - Inserts `transactions` record, posts balanced `ledger_entries`, updates `accounts.balance`, and marks idempotency key `COMPLETED`.
