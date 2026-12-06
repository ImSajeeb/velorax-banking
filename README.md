# VeloraX — Core Banking Platform & REST API

> **Engineering Trust in Every Transaction.**  
> A transaction-safe Core Banking Management System built with **Java 21**, **Spring Boot 3.4**, **Spring Security (JWT)**, **Spring Data JPA**, **MySQL 8**, **Flyway**, and **Thymeleaf**.  
> **Designed & Developed by Sajeeb Khan**

[![Java](https://img.shields.io/badge/Java-21-orange.svg)](#4-technology-stack-what-every-tool-does)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.4.3-brightgreen.svg)](#4-technology-stack-what-every-tool-does)
[![MySQL](https://img.shields.io/badge/MySQL-8%2B-blue.svg)](#7-database-design-a-to-z)
[![Architecture](https://img.shields.io/badge/Architecture-Modular%20Monolith-purple.svg)](#5-system-architecture--folder-map)
[![Accounting](https://img.shields.io/badge/Accounting-Double--Entry%20Ledger-teal.svg)](#3-how-velorax-keeps-money-safe)

---

## Table of Contents

1. [What Is VeloraX? (Simple Story + Technical Overview)](#1-what-is-velorax)
2. [Who Uses VeloraX? (Roles & Rules)](#2-who-uses-velorax-roles--rules)
3. [How VeloraX Keeps Money Safe (7 Core Engineering Ideas)](#3-how-velorax-keeps-money-safe)
4. [Technology Stack (What Every Tool Does)](#4-technology-stack-what-every-tool-does)
5. [System Architecture & Folder Map](#5-system-architecture--folder-map)
6. [Two Separated Web Portals (Client vs. Admin)](#6-two-separated-web-portals)
7. [Database Design A-to-Z (Tables, Triggers, Procedures & Functions)](#7-database-design-a-to-z)
8. [Step-by-Step Workflows (From Sign-Up to Recovery)](#8-step-by-step-workflows)
9. [Complete REST API Reference](#9-complete-rest-api-reference)
10. [How to Install & Run Step-by-Step](#10-how-to-install--run-step-by-step)
11. [Automated Tests & What They Prove](#11-automated-tests--what-they-prove)
12. [CV & Job Interview Guide](#12-cv--job-interview-guide)

---

## 1. What Is VeloraX?

### In Plain English (Imagine You Are 7 Years Old)
Imagine you and your friends keep your allowance money inside a real bank instead of under your pillow.

If a bank only wrote `"Ali has 100 taka"` on a whiteboard with a dry-erase marker, bad things could happen:
- Someone could erase `100` and write `500` by accident, and nobody would know why!
- If Ali clicked **"Send 70 taka"** two times very fast on a slow phone, the bank might send `140` taka by mistake!
- If two friends tried to take `70` taka out of the same `100` taka piggy bank at the exact same second, both might walk away with `70` taka and the piggy bank would owe `40` taka!

**VeloraX is a smart, super-careful digital bank** built to stop all of those mistakes:
- Every time money moves, VeloraX writes **two matching lines in a permanent pen notebook** (one line for where money came from, one line for where money went).
- Nobody is allowed to erase lines in that pen notebook — if a mistake happens, an admin writes a brand-new **"Undo / Reverse"** note instead.
- Before taking money out, VeloraX **locks the door** so only one person at a time can touch that account.
- Every payment request carries a **unique stamp (Request ID)** so clicking twice never pays twice.

### In Software Engineering Terms
**VeloraX** (`com.velorax`) is an enterprise-style **Modular Monolith** Core Banking REST API and integrated **Spring Boot + Thymeleaf** web application. Unlike basic CRUD apps that mutate a balance column directly, VeloraX implements **double-entry bookkeeping**, **trigger-enforced ledger immutability**, **pessimistic database row locking (`SELECT ... FOR UPDATE`)**, **deterministic deadlock-free lock ordering**, **SHA-256 idempotency controls**, **MySQL stored procedures & functions**, **role-based JWT security**, **approval workflows**, and **non-destructive soft-delete/recovery**.

---

## 2. Who Uses VeloraX? (Roles & Rules)

VeloraX strictly separates **Customers (Clients)** and **Bank Administrators (Admins)**:

| Capability | Customer (`ROLE_CUSTOMER`) | Administrator (`ROLE_ADMIN`) |
| :--- | :--- | :--- |
| **Register & Sign In** | Self-registers (`Waiting Approval`) & logs in | Logs in with Admin JWT role |
| **Approve / Suspend Customers** | Not allowed (`403 Forbidden`) | Approves waiting customers, writes suspension reasons, reactivates |
| **Open New Bank Account** | Must submit an **Account Request** (`PENDING`) | Approves/rejects requests, or opens directly for approved customers |
| **View & Manage Accounts** | Sees **only own active** accounts (hidden if deleted) | Sees all active/frozen/closed accounts + **Deleted Accounts Vault** |
| **Delete & Restore Accounts** | Cannot delete or see deleted accounts | Soft-deletes accounts (with reason) and restores them anytime |
| **Deposit & Withdraw** | Own active accounts only | Can assist on active accounts |
| **Transfer Funds** | **Own active source account only** | Blocked from transferring out of another customer's account (`403`) |
| **Reverse Transactions** | Not allowed (`403 Forbidden`) | Reverses posted transactions with offsetting ledger lines + audit reason |
| **Statements (JSON / CSV / PDF)** | Own non-deleted accounts only | Any account |
| **Reports & Audit Trail** | Own customer account summary only | Monthly summary, daily volume, status breakdown, reconciliation, audit logs |

---

## 3. How VeloraX Keeps Money Safe

### 1. Double-Entry Bookkeeping ("Two Matching Lines")
Whenever money moves, VeloraX posts **balanced `DEBIT` and `CREDIT` entries** in `ledger_entries` inside the same database transaction, verifying:

$$\text{Total Debit} = \text{Total Credit}$$

| Operation | Debit Entry | Credit Entry |
| :--- | :--- | :--- |
| **Deposit ৳10,000** | `1000-CASH-SETTLEMENT` (Bank cash asset ↑) | `2000-CUST-<account#>` (Customer deposit liability ↑) |
| **Withdraw ৳3,000** | `2000-CUST-<account#>` (Customer deposit liability ↓) | `1000-CASH-SETTLEMENT` (Bank cash asset ↓) |
| **Transfer ৳5,000 (A → B)** | `2000-CUST-<A>` (Sender liability ↓) | `2000-CUST-<B>` (Receiver liability ↑) |
| **Reversal** | Equal & opposite entries on a new `REVERSAL` transaction | Original transaction marked `REVERSED` |

### 2. Permanent Pen Notebook (Immutable Ledger)
- In Java, `LedgerEntry` is marked `@Immutable` with `updatable = false` on every column.
- In MySQL (`V2__routines.sql`), two database triggers (`trg_ledger_entries_prevent_update` and `trg_ledger_entries_prevent_delete`) throw SQL error `45000` if anyone ever tries to `UPDATE` or `DELETE` a row in `ledger_entries`.

### 3. Wait Your Turn (Pessimistic Locking & Deadlock Prevention)
- Suppose Account A has `৳10,000`, and two requests try to withdraw `৳7,000` at the exact same millisecond. VeloraX locks the account row using JPA `LockModeType.PESSIMISTIC_WRITE` (`SELECT ... FOR UPDATE`). Request 1 finishes (`৳3,000` left); Request 2 wakes up, sees only `৳3,000`, and is cleanly rejected (`422 INSUFFICIENT_FUNDS`). Balance **never** goes negative.
- For transfers between Account A and Account B, VeloraX **always acquires locks in ascending account ID order** (`min(idA, idB)` then `max(idA, idB)`) using a lightweight ID lookup first so Hibernate's L1 cache never holds stale balances before the lock is acquired. This prevents deadlocks even when A → B and B → A run concurrently.

### 4. Stamp Numbers (Idempotency Keys)
- Every deposit, withdrawal, and transfer requires an `Idempotency-Key` HTTP header (shown in the UI as **Request ID**).
- `IdempotencyService` computes a **SHA-256 hash** of the request body and reserves `(user_id, idempotency_key, endpoint)` in `idempotency_keys` (`PROPAGATION_REQUIRES_NEW`):
  - **Same key + same payload** → safely returns the saved original response without running the transaction twice.
  - **Same key + different payload** → rejected with `409 Conflict` (`IDEMPOTENCY_KEY_REUSED`).
  - **Concurrent duplicate in-flight** → rejected with `409 Conflict` (`IDEMPOTENCY_IN_PROGRESS`).

### 5. All-or-Nothing Transactions (`TransactionTemplate` + `BigDecimal`)
- Every financial posting runs inside a single ACID transaction boundary. If balance validation, ledger balancing, or persistence fails at any step, **the entire database transaction rolls back**.
- Monetary amounts use `java.math.BigDecimal` and MySQL `DECIMAL(19,4)` — never `float` or `double`.

### 6. Two-Step Customer & Account Approvals + Suspension Reasons
- Self-registered customers start as `INACTIVE` (**Waiting Approval**) and cannot request or open accounts until an Admin approves them (`ACTIVE`).
- Even after a customer is approved, they cannot directly create accounts (`POST /api/v1/accounts` returns `403` for non-admins); they submit an **Account Opening Request** (`POST /api/v1/account-requests`), which an Admin approves or rejects.
- If an Admin suspends a customer, the Admin enters a **written reason**, which the customer sees on a clickable alert banner on their home dashboard (`/dashboard`) and `/accounts`.

### 7. Safe Delete & Recovery Vault (Soft Delete)
- Admins can remove an account (`DELETE /api/v1/accounts/{id}` with a reason). Instead of destroying financial history, VeloraX sets `deleted_at`, `deleted_by_user_id`, and `deletion_reason`.
- The customer immediately stops seeing or using the account, while Admins can inspect it under **Deleted Accounts** and restore it anytime (`POST /api/v1/accounts/{id}/recover`).

---

## 4. Technology Stack (What Every Tool Does)

| Technology | Simple Explanation | How VeloraX Uses It |
| :--- | :--- | :--- |
| **Java 21** | The programming language | Core backend language (`records`, `switch` expressions, pattern matching) |
| **Spring Boot 3.4.3** | The main toolkit that runs the web server and wires everything together | Embedded Tomcat, dependency injection, REST controllers, validation, actuator |
| **Spring Security + JWT (JJWT 0.12.6)** | The security guard checking ID badges | Stateless Bearer JWT tokens, BCrypt password hashing, `@PreAuthorize` RBAC |
| **Spring Data JPA / Hibernate** | Translates Java objects into MySQL table rows | Entities, pessimistic locking queries, pagination, `ddl-auto: validate` |
| **MySQL 8+** | The permanent filing cabinet storing all bank data | Relational tables, constraints, triggers, SQL functions, stored procedures |
| **Flyway** | Automatic blueprint manager for the database | Runs migrations `V1` through `V5` automatically in version order |
| **Thymeleaf + HTML5/CSS3/JS** | Builds the web pages you click in the browser | Server-rendered portal shells + dynamic Fetch API, Light/Dark themes, SVG charts |
| **OpenPDF & Apache Commons CSV** | Exports bank statements to files | Generates downloadable `.pdf` and `.csv` account statements |
| **Springdoc OpenAPI / Swagger UI** | Interactive API manual | Auto-generates live API documentation at `/swagger-ui.html` |
| **JUnit 5, Mockito & H2** | Automated quality robots | Runs 12 unit & integration tests verifying security, concurrency, and accounting |
| **Docker & Docker Compose** | One-box packaging for MySQL + API | Reproducible containerized deployment |

---

## 5. System Architecture & Folder Map

```mermaid
flowchart TD
    Browser["Browser UI (Client Portal & Admin Portal) / Postman / Swagger"] --> Sec["Spring Security + JWT Filter"]
    Sec --> Web["WebPortalController (Thymeleaf Views)"]
    Sec --> Api["REST Controllers (/api/v1/*)"]
    Api --> Svc["Service Layer (@Transactional, Locking, Idempotency, Ledger Invariants)"]
    Svc --> Repo["Spring Data JPA & MySQL Stored Procedure JDBC Calls"]
    Repo --> MySQL[("MySQL 8 Database (12 Tables, Triggers, Procedures, Functions)")]
```

```text
e:\Velox
├── Dockerfile & docker-compose.yml            # Containerized MySQL + Spring Boot setup
├── pom.xml                                    # Maven dependencies & Java 21 build config
├── docs/architecture-and-erd.md               # Mermaid architecture & ERD documentation
├── postman/VeloraX-Core-Banking.postman_collection.json
└── src/
    ├── main/
    │   ├── java/com/velorax/
    │   │   ├── VeloraXApplication.java        # Spring Boot entry point
    │   │   ├── config/                        # Clock, BCryptPasswordEncoder, OpenApiConfig
    │   │   ├── common/                        # ApiResponse, PagedResponse, GlobalExceptionHandler
    │   │   ├── security/                      # JWT, SecurityConfig, AuthController, AuthService, User/Role
    │   │   ├── customer/                      # Customer profile, search, approval & suspension reasons
    │   │   ├── account/                       # Accounts, AccountTypes, Soft-delete, AccountRequests
    │   │   ├── transaction/                   # Deposit, Withdrawal, Transfer, Reversal, IdempotencyService
    │   │   ├── ledger/                        # Chart of accounts, immutable LedgerEntry, balance calculation
    │   │   ├── statement/                     # Stored-procedure statements + CSV/PDF export
    │   │   ├── reporting/                     # Monthly summary, daily volume, status summary, reconciliation
    │   │   ├── audit/                         # Immutable administrative audit trail
    │   │   └── web/                           # WebPortalController serving Client & Admin Thymeleaf pages
    │   └── resources/
    │       ├── application.yml                # MySQL, JPA validate, Flyway, JWT, Swagger settings
    │       ├── db/migration/
    │       │   ├── V1__init_schema.sql        # Core tables, FKs, check constraints, indexes
    │       │   ├── V2__routines.sql           # Immutability triggers, 3 functions, 3 stored procedures
    │       │   ├── V3__seed_data.sql          # Roles, SAVINGS/CURRENT types, 1000-CASH-SETTLEMENT
    │       │   ├── V4__account_soft_delete.sql# Soft-delete & recovery columns on accounts
    │       │   └── V5__customer_suspension_and_account_requests.sql
    │       ├── static/                        # velorax.css (Light/Dark themes), velorax.js, favicon.svg
    │       └── templates/                     # auth/, portal/ (Client), admin/ (Admin), fragments/
    └── test/                                  # Unit, security, banking, concurrency & UI tests
```

---

## 6. Two Separated Web Portals

VeloraX serves a built-in **Spring Boot + Thymeleaf** web interface with **Light & Dark Theme Switching** (`☾ Dark` / `☀ Light`), animated counters, SVG charts, and strict role isolation:

### Client Banking Portal (Midnight Sapphire Theme)
- `/login` & `/register` — Customer onboarding & JWT login (automatically routes `ROLE_ADMIN` to `/admin`, `ROLE_CUSTOMER` to `/dashboard`).
- `/dashboard` — **Client Home**: Total balance, **Virtual Bank Cards** (with Show/Hide account numbers & one-click **Copy #**), **Personal Cashflow SVG Chart** (Inflows vs. Outflows), recent transactions, and clickable **Suspension Reason** / **Waiting Approval** banners.
- `/accounts` — **My Accounts**: Request a new bank account (sent to Admin for approval), track request status (`Waiting Approval`, `Approved`, `Rejected`), copy account numbers, and run **Check Balance** (stored vs. ledger verification).
- `/transactions` — **Deposit, Withdraw & Send Money**: Live **Balance After** preview, Request ID (`Idempotency-Key`) control to test duplicate-payment protection, **Own Account** quick recipient chips, filtered transaction history, and **Transaction Breakdown (Debit & Credit)** modal.
- `/statements` — **My Statements**: Running-balance statement viewer + one-click **Download CSV** and **Download PDF**.
- `/profile` — **My Profile**: View KYC customer code/status and edit contact details.

### Admin Operations Portal (Obsidian Slate & Amber Theme · `ROLE_ADMIN` Guarded)
- Users without `ROLE_ADMIN` visiting any `/admin/**` route immediately see a **403 · Access Restricted** screen and zero admin API requests are executed. Users holding both `ROLE_ADMIN` and `ROLE_CUSTOMER` see a **Client | Admin** switcher in the sidebar.
- `/admin` — **Overview**: Monthly total volume, total customers/accounts, balance check summary, **Daily Transaction Total SVG Chart**, **Transaction Status Summary**, recent activity, and audit trail.
- `/admin/customers` — **Customers & Approval**: Pending-approval alert banner, status tabs (`All`, `Waiting Approval`, `Approved`, `Suspended`), live search, one-click **`Approve`**, **`+ Open Account`** right inside the directory, **Edit**, **Reactivate**, and **Suspend** (with required written reason modal).
- `/admin/accounts` — **Accounts & Archive**: Open accounts for approved customers, **Account Requests** approval/rejection tab, **Freeze / Unfreeze / Close** controls, **Delete (Safe Archive)** with reason, and **Deleted Accounts** tab to **Restore** deleted accounts.
- `/admin/transactions` — **Transactions & Reversals**: Platform-wide transaction search, Debit/Credit breakdown modal, and **Reverse** modal with audit reason.
- `/admin/reports` — **Reports & Logs**: Monthly summary (`sp_get_monthly_transaction_summary`), status breakdown, daily totals, **All Accounts Balance Check**, and searchable **Activity Logs**.

---

## 7. Database Design A-to-Z

Flyway automatically builds and updates the MySQL schema through 5 versioned migrations:
- **`V1__init_schema.sql`**: `users`, `roles`, `user_roles`, `customers`, `account_types`, `ledger_accounts`, `accounts`, `transactions`, `ledger_entries`, `idempotency_keys`, `audit_logs`.
- **`V2__routines.sql`**:
  - **Triggers**: `trg_ledger_entries_prevent_update`, `trg_ledger_entries_prevent_delete`.
  - **SQL Functions**: `fn_calculate_account_balance`, `fn_get_total_deposits`, `fn_get_total_withdrawals`.
  - **Stored Procedures**: `sp_generate_account_statement`, `sp_get_monthly_transaction_summary`, `sp_get_customer_account_summary`.
- **`V3__seed_data.sql`**: Seeds `ROLE_ADMIN`, `ROLE_CUSTOMER`, `SAVINGS` (min balance `৳500`, daily withdrawal limit `৳100,000`), `CURRENT` (min balance `৳0`, daily limit `৳500,000`), and system asset account `1000-CASH-SETTLEMENT`.
- **`V4__account_soft_delete.sql`**: Adds `deleted_at`, `deleted_by_user_id`, `deletion_reason` to `accounts`.
- **`V5__customer_suspension_and_account_requests.sql`**: Adds `suspension_reason`, `suspended_at`, `suspended_by_user_id` to `customers`, and creates the `account_requests` table.

See [docs/architecture-and-erd.md](docs/architecture-and-erd.md) for the Mermaid ERD diagram.

---

## 8. Step-by-Step Workflows

### A. New Customer Onboarding & Account Approval
1. Customer signs up at `/register` (`POST /api/v1/auth/register`) → profile is created with status `INACTIVE` (**Waiting Approval**).
2. Customer sees the **Waiting for Admin Approval** banner on `/dashboard` and `/accounts`.
3. Admin opens `/admin/customers`, sees the customer under **Waiting Approval**, and clicks **Approve** (`PATCH /api/v1/customers/{id}/status` → `ACTIVE`).
4. Customer submits a request at `/accounts` (`POST /api/v1/account-requests` → `PENDING`).
5. Admin reviews it under **Account Requests** in `/admin/accounts` and clicks **Approve & Open** (`POST /api/v1/account-requests/{id}/approve`) → VeloraX generates a unique 10-digit account number, creates a matching `2000-CUST-<account#>` liability ledger account, and opens the account.

### B. Customer Suspension & Reason Visibility
1. Admin clicks **Suspend** in `/admin/customers` and types a reason (e.g., *"Pending KYC document check"*).
2. When the customer logs in, `/dashboard` displays a clickable red banner: **Your Profile Is Suspended — Click here to view the reason**. Clicking opens the modal showing the Admin's exact message and timestamp.

### C. Safe Account Deletion & Recovery
1. Admin clicks **Delete** on an account in `/admin/accounts` and enters a reason (`DELETE /api/v1/accounts/{id}`).
2. The customer immediately loses visibility and cannot transact on it (`ACCOUNT_DELETED`). All historical transactions and ledger entries remain intact.
3. Admin can switch to the **Deleted Accounts** tab anytime and click **Restore** (`POST /api/v1/accounts/{id}/recover`).

---

## 9. Complete REST API Reference

Base Path: `/api/v1` (interactive docs at `/swagger-ui.html`)

| Module | Method | Endpoint | Access |
| :--- | :--- | :--- | :--- |
| **Auth** | `POST` | `/auth/register` | Public |
| **Auth** | `POST` | `/auth/login` | Public |
| **Auth** | `GET` | `/auth/me` | Authenticated |
| **Customers** | `POST` | `/customers` | Admin |
| **Customers** | `GET` | `/customers/me` | Authenticated |
| **Customers** | `GET` | `/customers/{id}` | Admin / Owner |
| **Customers** | `GET` | `/customers` | Admin (`?query=&status=`) |
| **Customers** | `PUT` | `/customers/{id}` | Admin / Owner |
| **Customers** | `PATCH` | `/customers/{id}/status` | Admin (with optional `reason`) |
| **Account Requests** | `POST` | `/account-requests` | Approved Customer |
| **Account Requests** | `GET` | `/account-requests/mine` | Authenticated |
| **Account Requests** | `GET` | `/account-requests` | Admin (`?status=`) |
| **Account Requests** | `POST` | `/account-requests/{id}/approve` | Admin |
| **Account Requests** | `POST` | `/account-requests/{id}/reject` | Admin |
| **Accounts** | `POST` | `/accounts` | Admin |
| **Accounts** | `GET` | `/accounts` | Admin / Owner (`?mineOnly=`) |
| **Accounts** | `GET` | `/accounts/{id}` | Admin / Owner (non-deleted) |
| **Accounts** | `GET` | `/accounts/{id}/balance` | Admin / Owner |
| **Accounts** | `PATCH` | `/accounts/{id}/status` | Admin (`ACTIVE`/`FROZEN`/`CLOSED`) |
| **Accounts** | `DELETE` | `/accounts/{id}` | Admin (Soft-delete) |
| **Accounts** | `GET` | `/accounts/deleted` | Admin (Deleted archive) |
| **Accounts** | `POST` | `/accounts/{id}/recover` | Admin (Restore deleted) |
| **Transactions** | `POST` | `/transactions/deposit` | Admin / Owner (`Idempotency-Key`) |
| **Transactions** | `POST` | `/transactions/withdrawal` | Admin / Owner (`Idempotency-Key`) |
| **Transactions** | `POST` | `/transactions/transfer` | **Source Owner Only** (`Idempotency-Key`) |
| **Transactions** | `POST` | `/transactions/{reference}/reverse` | Admin |
| **Transactions** | `GET` | `/transactions/{reference}` | Admin / Owner |
| **Transactions** | `GET` | `/transactions/history` | Admin / Owner (`?mineOnly=`) |
| **Ledger** | `GET` | `/ledger/transactions/{reference}` | Admin / Owner |
| **Statements** | `GET` | `/accounts/{accountId}/statement` | Admin / Owner (JSON) |
| **Statements** | `GET` | `/accounts/{accountId}/statement/csv` | Admin / Owner (CSV) |
| **Statements** | `GET` | `/accounts/{accountId}/statement/pdf` | Admin / Owner (PDF) |
| **Reporting** | `GET` | `/reports/monthly-summary` | Admin |
| **Reporting** | `GET` | `/reports/customer-accounts/{customerId}` | Admin / Owner |
| **Reporting** | `GET` | `/reports/daily-volume` | Admin |
| **Reporting** | `GET` | `/reports/status-summary` | Admin |
| **Reporting** | `GET` | `/reports/reconciliation` | Admin |
| **Audit** | `GET` | `/audit-logs` | Admin |

---

## 10. How to Install & Run Step-by-Step

### Option A: Run Locally (Java 21 + Maven + MySQL 8)

1. **Install Prerequisites**:
   - Java 21 (JDK 21)
   - Maven 3.9+
   - MySQL 8+

2. **Create the MySQL Database & User** (run in MySQL Workbench or CLI as `root`):
   ```sql
   CREATE DATABASE IF NOT EXISTS velorax
     CHARACTER SET utf8mb4
     COLLATE utf8mb4_unicode_ci;

   CREATE USER IF NOT EXISTS 'velorax_user'@'localhost' IDENTIFIED BY 'velorax_pass';
   GRANT ALL PRIVILEGES ON velorax.* TO 'velorax_user'@'localhost';

   -- Allows Flyway V2__routines.sql to create triggers, functions, and stored procedures
   SET GLOBAL log_bin_trust_function_creators = 1;

   FLUSH PRIVILEGES;
   ```

3. **Build & Run the Application**:
   ```bash
   mvn clean package
   java -jar target/velorax-core-banking-0.1.0-SNAPSHOT.jar
   ```
   Flyway will automatically execute `V1` through `V5` on startup.

4. **Open the App**:
   - **Web Portal**: [http://localhost:8080/login](http://localhost:8080/login)
   - **Swagger UI**: [http://localhost:8080/swagger-ui.html](http://localhost:8080/swagger-ui.html)
   - **Health Check**: [http://localhost:8080/actuator/health](http://localhost:8080/actuator/health)

5. **Create Your First Admin User** (after registering a username via `/register`):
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
   Sign out and sign back in to receive a fresh JWT containing `ROLE_ADMIN`.

### Option B: Run with Docker Compose
```bash
docker compose up --build
```

### Postman Collection
Import [postman/VeloraX-Core-Banking.postman_collection.json](postman/VeloraX-Core-Banking.postman_collection.json) into Postman to test endpoints directly.

---

## 11. Automated Tests & What They Prove

Run the entire test suite (no external database setup needed — uses an isolated H2 database in MySQL compatibility mode):

```bash
mvn test
```

All **12 tests across 6 test classes** verify:
- **`LedgerServiceTest` (4 tests)**: Enforces `Total Debit == Total Credit`, strictly positive amounts, and minimum 2-line double-entry postings.
- **`AuthAndSecurityIntegrationTest` (1 test)**: Registration, login, duplicate conflict (`409`), unauthenticated rejection (`401`), RBAC (`403`), unapproved customer blocked from requesting accounts, `403` when customer tries direct `POST /accounts`, Admin approval of `/account-requests`, owner-only transfers, and suspension reason persistence/visibility.
- **`BankingOperationsIntegrationTest` (1 test)**: Deposit, withdrawal, insufficient funds (`422`), minimum balance protection (`422`), self-transfer block, freeze enforcement, Admin reversal with balanced offsetting ledger entries, JSON/CSV/PDF statement export, monthly reporting, reconciliation, and audit logs.
- **`IdempotencyAndConcurrencyIntegrationTest` (3 tests)**:
  - Duplicate `Idempotency-Key` replays original response without double-crediting; mismatched payload returns `409 Conflict`.
  - **Race-condition safety**: Two simultaneous `৳7,000` withdrawals on a `৳10,000` account allow **only 1 to succeed**, leaving `৳3,000.00` reconciled (never negative).
  - **Deadlock safety**: 10 concurrent opposing transfers (`A → B` and `B → A`) complete cleanly without deadlocks while preserving total funds.
- **`AccountSoftDeleteAndRecoveryIntegrationTest` (1 test)**: Admin soft-deletes a funded account with a reason; customer cannot see, check balance, download statement, or transact on it; Admin views it in `/accounts/deleted` and restores it cleanly.
- **`CustomerAndReportingIntegrationTest` (1 test)**: Admin customer creation/search/update/suspension, daily withdrawal limit enforcement (`৳100,000` on Savings), zero-balance close rule, daily volume, and status summary.
- **`WebPortalIntegrationTest` (1 test)**: Verifies all Thymeleaf views (`/login`, `/register`, `/dashboard`, `/accounts`, `/transactions`, `/statements`, `/profile`, `/admin/**`) and static assets render cleanly (`200 OK`).

---

## 12. CV & Job Interview Guide

### Suggested CV Entry
**VeloraX — Core Banking Platform & REST API** | *Java 21, Spring Boot 3, Spring Security (JWT), Spring Data JPA, MySQL 8, Flyway, Thymeleaf, JUnit 5*
- Engineered a modular monolithic Core Banking REST API and dual-portal web application (Client Banking & Admin Operations) enforcing strict RBAC and resource ownership.
- Implemented double-entry bookkeeping with immutable ledger records (enforced via JPA `@Immutable` and MySQL `BEFORE UPDATE/DELETE` triggers) to ensure full financial traceability and `Total Debit == Total Credit` invariants.
- Protected deposits, withdrawals, and transfers against race conditions, deadlocks, and duplicate retries using pessimistic write locks (`SELECT ... FOR UPDATE`), deterministic ascending ID lock ordering, and SHA-256 `Idempotency-Key` controls.
- Built Flyway-managed MySQL 8 schema migrations (`V1`–`V5`), SQL stored procedures/functions for running-balance statements and monthly summaries, OpenPDF/CSV exports, soft-delete account recovery, and approval workflows backed by automated concurrency & integration tests.

### Key Interview Topics You Can Walk Through With This Project
1. **Why `BigDecimal` instead of `double`?** Floating-point precision loss in financial calculations.
2. **Why Pessimistic Locking + Deterministic ID Ordering?** Preventing lost updates/negative balances under concurrent withdrawals and preventing lock-order deadlocks on opposing transfers — plus avoiding Hibernate L1-cache stale reads before locking.
3. **How Idempotency Keys Work:** `REQUIRES_NEW` key reservation, SHA-256 request hashing, replay vs. `409 Conflict` on payload mismatch.
4. **Why Double-Entry + Soft Delete instead of Updating/Deleting Rows?** Full auditability, non-repudiation via reversal entries, and safe account recovery without breaking foreign keys or ledger history.
