# VeloraX – System Architecture & Database Design

## 1. Layered Modular Monolith Architecture

```mermaid
flowchart TD
    Client["REST Clients (Swagger UI / Postman / External Apps)"] --> Security["Spring Security + JWT Filter"]
    WebUI["Thymeleaf Portals (Client Banking & Admin Console)"] --> WebCtrl["WebPortalController & REST API Calls"]
    WebCtrl --> Security
    Security --> Controllers["REST Controllers (/api/v1/*)"]
    Controllers --> Services["Domain Services (@Transactional, Pessimistic Locking, Idempotency)"]
    Services --> Repos["Spring Data JPA & Stored Procedure JDBC Repositories"]
    Repos --> DB[("MySQL 8 Database (Flyway V1-V5, Triggers, Routines)")]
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
    USERS ||--o{ CUSTOMERS : "suspends (suspended_by_user_id)"
    USERS ||--o{ ACCOUNTS : "soft_deletes (deleted_by_user_id)"
    USERS ||--o{ ACCOUNT_REQUESTS : "reviews"

    CUSTOMERS ||--o{ ACCOUNTS : "holds"
    CUSTOMERS ||--o{ ACCOUNT_REQUESTS : "submits"
    ACCOUNT_TYPES ||--o{ ACCOUNTS : "classifies"
    LEDGER_ACCOUNTS ||--|| ACCOUNTS : "backs"
    ACCOUNTS |o--o| ACCOUNT_REQUESTS : "opened_from"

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
   - Validates account status (not soft-deleted or frozen/closed), customer status (`ACTIVE`), currency, available funds, minimum balance, and daily withdrawal limit.
   - Inserts `transactions` record, posts balanced `ledger_entries`, updates `accounts.balance`, and marks idempotency key `COMPLETED`.

## 5. Approval, Suspension & Soft-Delete Lifecycle (V4–V5)

1. **Customer Onboarding:** Self-registered users start as `INACTIVE` (Waiting Approval). An admin approves (`ACTIVE`) or suspends (`SUSPENDED` with required `suspension_reason` and `suspended_at`).
2. **Account Requests:** Approved customers submit rows in `account_requests` (`PENDING`). Only `ROLE_ADMIN` can approve (creating an `Account` + linked `2000-CUST-*` `LedgerAccount`) or reject with a note.
3. **Account Soft-Delete & Recovery:** Admin deletion sets `accounts.deleted_at`, `deleted_by_user_id`, and `deletion_reason` while preserving all `transactions` and `ledger_entries`. Deleted accounts are excluded from customer queries and recoverable only by admins.
