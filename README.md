# VeloraX — Core Banking Platform & REST API

A transaction-safe core banking backend and dual-portal web application built with **Java 21**, **Spring Boot 3**, **Spring Security (JWT)**, **Spring Data JPA**, **MySQL 8**, **Flyway**, and **Thymeleaf**.

Designed and developed by **Sajeeb Khan**.

---

## Overview

Most sample banking apps simply store a number in a `balance` column and overwrite it on every request. That breaks down quickly in real systems: network retries can charge a user twice, simultaneous withdrawals can push a balance negative, and editing balances directly leaves no audit trail.

**VeloraX** addresses those failure modes directly:

- **Every transaction produces balanced ledger entries** (`Total Debit = Total Credit`) stored in an append-only `ledger_entries` table.
- **Database rows are locked before balance checks** using `SELECT ... FOR UPDATE`, and transfers acquire locks in ascending account ID order to prevent deadlocks.
- **Duplicate requests are caught** using client-supplied `Idempotency-Key` headers paired with SHA-256 request payload hashes.
- **Customer onboarding and account creation are gated by admin approval**, with written audit reasons for suspensions, reversals, rejections, and soft-deleted accounts.
- **Client and Admin interfaces are strictly separated** in both API authorization and the web UI.

---

## Key Features & Business Rules

### 1. Role Separation (Client vs. Administrator)
- **Customers (`ROLE_CUSTOMER`)** can view only their own profile, approved accounts, statements, and personal transactions. They cannot open accounts directly, view other customers, or access admin pages.
- **Administrators (`ROLE_ADMIN`)** manage customer approvals, account opening requests, account status changes (freeze, unfreeze, close, soft-delete, restore), transaction reversals, financial reports, and audit logs.
- **Owner-Only Transfers:** Even administrators cannot transfer funds out of another customer's bank account (`403 Forbidden`). Only the source account owner can initiate a transfer.

### 2. Customer Approval & Suspension Workflow
- Newly registered customers start with status `INACTIVE` (**Waiting Approval**) and cannot request or open a bank account until an administrator approves them (`ACTIVE`).
- When suspending a customer, the administrator records a **written suspension reason**. Suspended customers see an alert banner on their dashboard and can click it to view the exact reason and suspension timestamp.

### 3. Account Opening Requests & Safe Deletion
- Once approved, a customer submits an **Account Opening Request** (`Savings` or `Current`). An administrator reviews and approves (or rejects with a note) each request before the account is created.
- Deleting an account from the admin console performs a **soft delete** (`deleted_at`, `deleted_by_user_id`, `deletion_reason`) rather than erasing financial history. The account is immediately hidden from the customer and blocked from transactions, while administrators can view it under **Deleted Accounts** and restore it anytime.

### 4. Financial Operations & Double-Entry Ledger
- **Deposits, Withdrawals, Transfers & Reversals:** All amounts use `BigDecimal` (`DECIMAL(19,4)` in MySQL) inside atomic transactions.
- **Business Rules Enforced:** Active account & customer checks, currency matching, minimum balance enforcement (`৳500` for Savings, `৳0` for Current), daily withdrawal limits (`৳100,000` Savings, `৳500,000` Current), and no self-transfers.
- **Immutable Ledger:** `LedgerEntry` is marked `@Immutable` in JPA, and MySQL triggers (`trg_ledger_entries_prevent_update`, `trg_ledger_entries_prevent_delete`) reject any `UPDATE` or `DELETE` on `ledger_entries`. Corrections are handled through offsetting `REVERSAL` transactions.

### 5. Statements, Reports & Exports
- Account statements calculate opening, running, and closing balances from posted ledger entries (via MySQL stored procedure `sp_generate_account_statement`) and export to **JSON**, **CSV**, and **PDF**.
- Admin reports include monthly transaction summaries (`sp_get_monthly_transaction_summary`), customer account summaries (`sp_get_customer_account_summary`), daily posted volume, transaction status counts, full balance-to-ledger reconciliation, and paginated audit logs.

---

## Web Portals

VeloraX includes a built-in **Thymeleaf** web interface styled with a **Light / Dark theme toggle** and backed directly by the JWT REST API:

### Client Banking Portal
- `/login`, `/register` — Customer sign-up and JWT login (admins route to `/admin`; customers route to `/dashboard`).
- `/dashboard` — Balance summary, virtual account cards (with show/hide account numbers and copy button), personal inflow/outflow chart, recent transactions, and clickable approval/suspension notices.
- `/accounts` — Request new accounts, track request status (`Waiting Approval`, `Approved`, `Rejected`), check balance vs. ledger totals, and copy account numbers.
- `/transactions` — Deposit, withdraw, and transfer money on own active accounts with live balance-after preview, Request ID (`Idempotency-Key`) control, quick own-account chips, transaction history filters, and debit/credit breakdown modal.
- `/statements` — Date-range statement viewer with **CSV** and **PDF** downloads.
- `/profile` — View customer ID/status and update personal contact details.

### Admin Operations Portal
*(Protected by `ROLE_ADMIN` checks in both Spring Security and the UI)*
- `/admin` — Platform totals, balance reconciliation summary, daily transaction chart, status breakdown, recent transactions, and recent audit activity.
- `/admin/customers` — Pending-approval queue, status filter tabs, one-click approve, inline open-account modal, edit profile, and suspend-with-reason modal.
- `/admin/accounts` — Pending **Account Requests** tab (approve & open or reject with note), active/frozen account controls, balance check, soft-delete modal, and **Deleted Accounts** tab with one-click restore.
- `/admin/transactions` — Cross-customer transaction search, debit/credit breakdown, and reversal modal with audit reason.
- `/admin/reports` — Monthly summaries, daily volume, status breakdown, full account-to-ledger reconciliation table, and searchable audit logs.

---

## Screenshots

| Sign In | Client Dashboard |
| :---: | :---: |
| ![VeloraX Sign In](docs/screenshots/login-page.jpg) | ![Client Dashboard](docs/screenshots/client-dashboard.jpg) |

**Admin Operations Overview**

![Admin Operations Overview](docs/screenshots/admin-overview.jpg)

---

## Tech Stack

| Layer | Technology |
| :--- | :--- |
| Language & Runtime | Java 21 |
| Framework | Spring Boot 3.4.3 (Web, Data JPA, Security, Validation, Actuator, Thymeleaf) |
| Authentication | Stateless JWT (`jjwt` 0.12.6) + BCrypt password hashing |
| Database | MySQL 8+ with Flyway schema migrations (`V1`–`V5`) |
| Exports & Docs | OpenPDF 2.0.3, Apache Commons CSV 1.13.0, Springdoc OpenAPI / Swagger UI |
| Testing | JUnit 5, Mockito, Spring Boot Test, Spring Security Test, H2 (MySQL mode) |
| Containerization | Docker & Docker Compose |

---

## Project Structure

```text
├── Dockerfile
├── docker-compose.yml
├── pom.xml
├── docs/
│   ├── architecture-and-erd.md
│   └── screenshots/
├── postman/
│   └── VeloraX-Core-Banking.postman_collection.json
└── src/
    ├── main/
    │   ├── java/com/velorax/
    │   │   ├── VeloraXApplication.java
    │   │   ├── account/       # Accounts, AccountTypes, AccountRequests, soft-delete/recovery
    │   │   ├── audit/         # AuditLog entity, service, and admin controller
    │   │   ├── common/        # ApiResponse, PagedResponse, domain exceptions & handler
    │   │   ├── config/        # Clock, PasswordEncoder, OpenAPI config
    │   │   ├── customer/      # Customer profiles, approval, suspension reasons
    │   │   ├── ledger/        # Chart of accounts, immutable entries, balance queries
    │   │   ├── reporting/     # Monthly/daily/status reports & balance reconciliation
    │   │   ├── security/      # JWT filter, service, User/Role entities, AuthController
    │   │   ├── statement/     # Statement generation & CSV/PDF exports
    │   │   ├── transaction/   # Deposit, withdrawal, transfer, reversal, IdempotencyService
    │   │   └── web/           # WebPortalController for Client & Admin Thymeleaf pages
    │   └── resources/
    │       ├── application.yml
    │       ├── db/migration/  # Flyway SQL migrations (V1 to V5)
    │       ├── static/        # CSS, JS, favicon
    │       └── templates/     # Thymeleaf views (auth, portal, admin, fragments)
    └── test/                  # Unit, security, banking, concurrency, and portal tests
```

---

## Database Schema & Migrations

Flyway applies five migrations in `src/main/resources/db/migration`:

1. **`V1__init_schema.sql`** — Core tables (`users`, `roles`, `user_roles`, `customers`, `account_types`, `ledger_accounts`, `accounts`, `transactions`, `ledger_entries`, `idempotency_keys`, `audit_logs`) with foreign keys, check constraints, and indexes.
2. **`V2__routines.sql`** — Ledger immutability triggers (`trg_ledger_entries_prevent_update`, `trg_ledger_entries_prevent_delete`), SQL functions (`fn_calculate_account_balance`, `fn_get_total_deposits`, `fn_get_total_withdrawals`), and stored procedures (`sp_generate_account_statement`, `sp_get_monthly_transaction_summary`, `sp_get_customer_account_summary`).
3. **`V3__seed_data.sql`** — Reference roles (`ROLE_ADMIN`, `ROLE_CUSTOMER`), account types (`SAVINGS`, `CURRENT`), and system cash settlement account (`1000-CASH-SETTLEMENT`).
4. **`V4__account_soft_delete.sql`** — Soft-delete metadata columns on `accounts` (`deleted_at`, `deleted_by_user_id`, `deletion_reason`).
5. **`V5__customer_suspension_and_account_requests.sql`** — Suspension columns on `customers` and the `account_requests` table.

See [docs/architecture-and-erd.md](docs/architecture-and-erd.md) for the entity-relationship and workflow diagrams.

---

## REST API Endpoints

Base URL: `/api/v1` (Swagger UI available at `/swagger-ui.html`)

| Module | Method | Endpoint | Access |
| :--- | :--- | :--- | :--- |
| Auth | `POST` | `/auth/register` | Public |
| Auth | `POST` | `/auth/login` | Public |
| Auth | `GET` | `/auth/me` | Authenticated |
| Customers | `POST` | `/customers` | Admin |
| Customers | `GET` | `/customers/me` | Authenticated |
| Customers | `GET` | `/customers/{id}` | Admin / Owner |
| Customers | `GET` | `/customers` | Admin (`?query=&status=`) |
| Customers | `PUT` | `/customers/{id}` | Admin / Owner |
| Customers | `PATCH` | `/customers/{id}/status` | Admin |
| Account Requests | `POST` | `/account-requests` | Approved Customer |
| Account Requests | `GET` | `/account-requests/mine` | Authenticated |
| Account Requests | `GET` | `/account-requests` | Admin (`?status=`) |
| Account Requests | `POST` | `/account-requests/{id}/approve` | Admin |
| Account Requests | `POST` | `/account-requests/{id}/reject` | Admin |
| Accounts | `POST` | `/accounts` | Admin |
| Accounts | `GET` | `/accounts` | Admin / Owner (`?mineOnly=`) |
| Accounts | `GET` | `/accounts/{id}` | Admin / Owner |
| Accounts | `GET` | `/accounts/{id}/balance` | Admin / Owner |
| Accounts | `PATCH` | `/accounts/{id}/status` | Admin |
| Accounts | `DELETE` | `/accounts/{id}` | Admin (Soft-delete) |
| Accounts | `GET` | `/accounts/deleted` | Admin |
| Accounts | `POST` | `/accounts/{id}/recover` | Admin |
| Transactions | `POST` | `/transactions/deposit` | Admin / Owner (`Idempotency-Key`) |
| Transactions | `POST` | `/transactions/withdrawal` | Admin / Owner (`Idempotency-Key`) |
| Transactions | `POST` | `/transactions/transfer` | Source Owner (`Idempotency-Key`) |
| Transactions | `POST` | `/transactions/{reference}/reverse` | Admin |
| Transactions | `GET` | `/transactions/{reference}` | Admin / Owner |
| Transactions | `GET` | `/transactions/history` | Admin / Owner (`?mineOnly=`) |
| Ledger | `GET` | `/ledger/transactions/{reference}` | Admin / Owner |
| Statements | `GET` | `/accounts/{accountId}/statement` | Admin / Owner |
| Statements | `GET` | `/accounts/{accountId}/statement/csv` | Admin / Owner |
| Statements | `GET` | `/accounts/{accountId}/statement/pdf` | Admin / Owner |
| Reporting | `GET` | `/reports/monthly-summary` | Admin |
| Reporting | `GET` | `/reports/customer-accounts/{customerId}` | Admin / Owner |
| Reporting | `GET` | `/reports/daily-volume` | Admin |
| Reporting | `GET` | `/reports/status-summary` | Admin |
| Reporting | `GET` | `/reports/reconciliation` | Admin |
| Audit | `GET` | `/audit-logs` | Admin |

---

## Getting Started

### Option 1: Local Setup (Java 21 + Maven + MySQL 8)

1. **Create the MySQL database and user:**
   ```sql
   CREATE DATABASE IF NOT EXISTS velorax
     CHARACTER SET utf8mb4
     COLLATE utf8mb4_unicode_ci;

   CREATE USER IF NOT EXISTS 'velorax_user'@'localhost' IDENTIFIED BY 'velorax_pass';
   GRANT ALL PRIVILEGES ON velorax.* TO 'velorax_user'@'localhost';

   -- Required for triggers, functions, and stored procedures in V2__routines.sql
   SET GLOBAL log_bin_trust_function_creators = 1;

   FLUSH PRIVILEGES;
   ```

2. **Build and run:**
   ```bash
   mvn clean package
   java -jar target/velorax-core-banking-0.1.0-SNAPSHOT.jar
   ```
   Flyway runs `V1`–`V5` automatically on startup. You can override database or JWT settings via environment variables (`DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`).

3. **Access the application:**
   - Web Portal: `http://localhost:8080/login`
   - Swagger UI: `http://localhost:8080/swagger-ui.html`
   - Health Check: `http://localhost:8080/actuator/health`

4. **Grant admin access to a registered user:**
   ```sql
   USE velorax;

   INSERT INTO user_roles (user_id, role_id)
   SELECT u.id, r.id FROM users u, roles r
   WHERE u.username = 'YOUR_USERNAME' AND r.name = 'ROLE_ADMIN';

   UPDATE customers c
   JOIN users u ON u.id = c.user_id
   SET c.status = 'ACTIVE'
   WHERE u.username = 'YOUR_USERNAME';
   ```
   Sign out and log back in so the issued JWT includes `ROLE_ADMIN`.

### Option 2: Docker Compose
```bash
docker compose up --build
```

### Postman Collection
Import `postman/VeloraX-Core-Banking.postman_collection.json` to test the REST API endpoints directly.

---

## Running Tests

The test suite runs against an in-memory H2 database configured in MySQL compatibility mode (`application-test.yml`):

```bash
mvn test
```

What the 12 tests cover:
- **`LedgerServiceTest`:** Balanced debit/credit validation, positive amounts, and multi-line enforcement.
- **`AuthAndSecurityIntegrationTest`:** Registration, login, conflict handling, JWT & RBAC boundaries, customer approval gating, blocking direct `POST /accounts` by customers, `/account-requests` approval flow, owner-only transfers, and suspension reason persistence.
- **`BankingOperationsIntegrationTest`:** End-to-end deposit, withdrawal, minimum balance and insufficient-funds rules, transfer, freeze enforcement, admin reversal, JSON/CSV/PDF statement generation, reporting, reconciliation, and audit logs.
- **`IdempotencyAndConcurrencyIntegrationTest`:** Idempotent request replay, mismatched payload conflict (`409`), simultaneous withdrawal race-condition safety (preventing negative balances), and concurrent opposing transfers without deadlocks.
- **`AccountSoftDeleteAndRecoveryIntegrationTest`:** Admin soft-delete with reason, hiding deleted accounts from customer views/transactions/statements, and full recovery.
- **`CustomerAndReportingIntegrationTest`:** Admin customer CRUD, daily withdrawal limit enforcement, account closure rules, and summary reports.
- **`WebPortalIntegrationTest`:** Rendering verification for all Client and Admin Thymeleaf pages and static assets.
