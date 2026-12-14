# VaultBank

[![CI](https://github.com/I-am-Rishabh/VaultBank/actions/workflows/ci.yml/badge.svg)](https://github.com/I-am-Rishabh/VaultBank/actions/workflows/ci.yml)

A digital banking system built as production-style software, not a CRUD demo: a **double-entry ledger** that is
always balanced, **concurrency-safe transfers**, **idempotent payment APIs**, fixed deposits with quarterly
compounding, loans with credit scoring, EMI schedules and nightly auto-debit, an admin console and an
**append-only audit log**.

**Live demo: https://vaultbank-demo-4pud.onrender.com.** Register as a customer to try it. It runs on a free plan, so the
first visit after a quiet period shows a "waking up" screen for a few minutes.

**Stack:** Java 21 · Spring Boot 4 · Spring Security (JWT) · Spring Data JPA · PostgreSQL 17 · Flyway ·
Testcontainers · React 19 · TypeScript · Vite · Tailwind · React Query · Recharts · Docker · GitHub Actions

---

## Contents
- [Quick start](#quick-start)
- [Deploying to Render](#deploying-to-render)
- [Architecture](#architecture)
- [How money moves: the ledger](#how-money-moves-the-ledger)
- [Key design decisions](#key-design-decisions)
- [Business rules](#business-rules)
- [API](#api)
- [Local development](#local-development)
- [Testing](#testing)
- [Configuration](#configuration)
- [Project structure](#project-structure)
- [Before going to production](#before-going-to-production)

---

## Quick start

Requires Docker Desktop (or Docker Engine with Compose v2).

```bash
cp .env.example .env                 # Windows PowerShell: Copy-Item .env.example .env
# edit .env: set DB_PASSWORD, and JWT_SECRET to the output of:  openssl rand -base64 64
docker compose up -d --build         # first build takes a few minutes (Maven + npm downloads)
```

| What | URL |
|---|---|
| Web app | http://localhost:3000 |
| Swagger UI | http://localhost:3000/swagger-ui.html |
| Demo admin | `admin@vaultbank.com` / `Admin@123` |

Check the stack end to end (the same script CI runs):

```bash
./scripts/smoke-test.sh http://localhost:3000     # Git Bash on Windows works too
```

### A five-minute demo
1. **Register** with PAN `DEMOX0800Z`. The mock credit bureau gives sandbox PANs whose digits are 0300–0900
   exactly that score, so this customer scores **800 (Excellent)**. Use a 1960 birth date to get senior-citizen FD rates.
2. **Accounts:** open a savings account and deposit ₹5,00,000.
3. **Transfer:** send ₹1,20,000 to `10000000017`. Above ₹1,00,000 to another customer, the money is **held for review**.
   Typing `10000000018` is rejected on the spot: account numbers carry a Luhn check digit.
4. **Fixed deposits:** watch the live quote, open an FD, then preview the premature-withdrawal penalty.
5. **Loans:** preview ₹3,00,000 over 24 months (instant approval at 800), apply, then accept: the money is disbursed through the ledger.
6. Sign in as **admin**: approve the held transfer, freeze an account, change a rate, read the audit log.
   With `DEMO_TIME_TRAVEL_ENABLED=true`, run the EMI job "as of" a future date to see auto-debit, missed EMIs, late fees and the credit-score penalty.

---

## Deploying to Render

[render.yaml](render.yaml) is a Render Blueprint that sets up the public demo on Render's free tier:
- a **static site** for the React app, served from Render's CDN;
- a **Docker web service** for the API;
- a **PostgreSQL** database that accepts only internal connections.

1. **Choose an admin password.** Then get its BCrypt hash, for example:
   ```bash
   docker run --rm httpd:2.4-alpine htpasswd -nbB -C 10 admin 'YourStrongPassword' | cut -d: -f2
   ```
   Render receives only the hash, never the password. Keep the password private, unlike the local demo's `Admin@123`.
2. On Render: **New → Blueprint**. Connect this repository and paste the hash when Render asks for `ADMIN_PASSWORD_HASH`.
   Render creates all three resources and generates the JWT signing key itself.
3. Open the static site's URL (for this repo's demo: https://vaultbank-demo-4pud.onrender.com). If Render gave either service a different URL (service names are global), update two settings:
   - `VITE_API_BASE_URL` on the static site, then redeploy it;
   - `CORS_ALLOWED_ORIGINS` on the API.

After that, every push to `main` redeploys whichever service changed.

**What the free tier means:**
- **The API sleeps after 15 idle minutes**, and a cold start takes about 4–5 minutes. It was measured locally
  under the same 512 MB / 0.1 CPU limits, already with the class-data-sharing archive the image builds. Visitors see
  a "waking up" screen during that time instead of errors.
- **The free database is deleted 30 days after creation** (Render gives 14 more days to upgrade) and has no
  backups. Move it to a paid plan to keep the data, or [reset it every month](#resetting-the-free-database-every-month) to stay free.
- Free services can't receive private-network traffic, so here the browser calls the API's public URL directly
  (CORS). In docker compose, nginx proxies the API instead.

### Resetting the free database every month

You can keep the demo free by replacing the database before it expires. Render allows one free database at a time,
so the old one has to go first. **All demo data is lost**: users, accounts, transactions, FDs and loans. The app
rebuilds everything else by itself when it starts. Flyway recreates the tables, the bank's internal accounts, the rate
tables and the admin account. The admin password doesn't change, because the API keeps its `ADMIN_PASSWORD_HASH`
setting. All other API settings, such as the JWT key and CORS, stay as they are.

Set a calendar reminder for about 25 days after each reset. Render also emails a warning before the database expires.

1. **Delete the old database.** In the Render dashboard, open `vaultbank-demo-db` → **Settings** → **Delete Database**,
   and type its name to confirm.
2. **Recreate it from the Blueprint.** Open **Blueprints** → the VaultBank Blueprint → **Manual Sync**. The review
   shows the missing `vaultbank-demo-db` being created. Apply it. Render creates a new free database and points the
   API's `DB_*` settings at it.
3. **Restart the API** once the database shows *Available*. The API normally redeploys by itself when its settings change.
   If it doesn't, open `vaultbank-demo-api` → **Manual Deploy** → **Deploy latest commit**.
4. **Check that it worked.** The API's **Logs** should show `Successfully applied 7 migrations` and then
   `Started VaultBankApplication`. Open the site, log in as admin, and register a test customer.

If the API logs show database connection errors after the reset, the settings weren't updated. Open the new
database's **Connect** panel and copy its internal hostname, port, database, username and password. Put them into
`vaultbank-demo-api` → **Environment** as `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME` and `DB_PASSWORD`, then
save. The API redeploys.

---

## Architecture

```mermaid
flowchart LR
    B["Browser<br/>React SPA"]

    subgraph compose["docker compose"]
        direction LR
        N["nginx (web)<br/>static files + reverse proxy<br/>CSP, caching, X-Forwarded-*"]
        subgraph app["Spring Boot (backend)"]
            direction TB
            F["Security filter chain<br/>JWT auth, CORS, error JSON"]
            C["Controllers<br/>DTOs + Bean Validation"]
            S["Services<br/>transactions, locking, rules"]
            L["LedgerService<br/>double-entry postings"]
            A["AuditService"]
            J["Schedulers<br/>FD maturity, EMI auto-debit,<br/>token + idempotency cleanup"]
            R["Spring Data JPA repositories"]
            F --> C --> S
            S --> L & A
            J --> S
            S --> R
            L --> R
        end
        P[("PostgreSQL<br/>Flyway migrations<br/>append-only triggers")]
    end

    B -- "/ (SPA)" --> N
    B -- "/api/v1 (JWT)" --> N
    N -- "proxy" --> F
    R --> P
```

- **One origin.** nginx serves the React build and proxies `/api`, so the browser never makes a cross-origin call. In
  development, Vite's dev server plays the same role.
- **Packages by feature** (`account`, `transaction`, `ledger`, `fd`, `loan`, `credit`, `admin`, `audit`, …), each with its own
  controller → service → repository layers. Entities never leave the service layer; controllers speak DTOs only.
- **The backend is not published** by compose. Everything goes through nginx, which is also the only party allowed to
  tell the backend the client's IP (see [forwarded headers](#key-design-decisions)).

### A transfer, step by step

```mermaid
sequenceDiagram
    autonumber
    participant UI as React
    participant API as TransactionController
    participant TX as TransactionService
    participant DB as PostgreSQL

    UI->>API: POST /transactions/transfer<br/>Idempotency-Key: 7f3c…
    API->>TX: transfer(user, request, key)
    TX->>DB: BEGIN
    TX->>DB: INSERT idempotency key (or find it)
    alt key already completed
        DB-->>TX: stored response
        TX-->>UI: 201 + Idempotent-Replayed: true (nothing moves twice)
    else new key
        TX->>DB: lock user row (serialises the daily-limit check)
        TX->>DB: SELECT … FOR UPDATE both accounts, lower id first
        TX->>TX: checks: ownership, status, balance, ₹2L daily limit
        TX->>DB: transaction + 2 ledger entries (debit = credit)<br/>> ₹1L to others: credit INT-HOLD, status PENDING_REVIEW
        TX->>DB: audit_logs row, idempotency response
        TX->>DB: COMMIT
        TX-->>UI: 201 Created
    end
```

---

## How money moves: the ledger

Every account's balance is the result of its ledger entries, and **every transaction posts entries that sum to zero**.
The bank's own books are internal accounts, so even deposits, interest and fees are two-sided:

| Internal account | Represents |
|---|---|
| `INT-CASH` | the cash vault: the other side of deposits and withdrawals |
| `INT-HOLD` | suspense: transfers held for review |
| `INT-FD` / `INT-FD-INTEREST` | FD principal owed to depositors / interest expense |
| `INT-LOAN` / `INT-LOAN-INTEREST` / `INT-LOAN-FEES` | loans receivable / interest income / late-fee income |

Example: an EMI of ₹8,838.17 (₹7,921.50 principal + ₹916.67 interest):

| Account | Debit | Credit |
|---|---:|---:|
| Customer savings | 8,838.17 | |
| INT-LOAN (receivable shrinks) | | 7,921.50 |
| INT-LOAN-INTEREST (income) | | 916.67 |
| **Total** | **8,838.17** | **8,838.17** |

Invariants the integration tests check across the whole database after each flow:
- every transaction's entries balance (debits = credits);
- each account's stored balance equals credits − debits of its entries;
- the trial balance (all balances summed) is exactly **0.00**;
- no customer account is negative;
- `INT-FD` holds the principal of active FDs; `INT-LOAN` mirrors the outstanding principal of running loans.

And the database itself refuses to rewrite history: triggers reject `UPDATE`, `DELETE` and `TRUNCATE` on ledger entries and audit logs.

---

## Key design decisions

**Money:** `BigDecimal` at scale 2 with `HALF_EVEN` (banker's) rounding everywhere, `NUMERIC(19,2)` in PostgreSQL. No `double` ever touches an amount.

**Concurrency: pessimistic locks in a global order.** Two opposite transfers (A→B and B→A) locking "source then
destination" would deadlock. Every money movement locks in one order: idempotency key → user row → FD/loan row →
accounts by **ascending id**. `TransferConcurrencyIT` fires 100 parallel transfers across a set of accounts and
asserts no deadlock, no lost update and an unchanged total. A `lock_timeout` of 5 s turns a stuck lock into a
retryable `409`, never a hung request.

**Idempotency** (`Idempotency-Key` header on every money-moving POST). The key is stored in the **same database
transaction** as the payment, so "payment committed but key not saved" cannot happen. A retry with the same key
replays the stored response (`Idempotent-Replayed: true`); the same key with a different body is a `409`. The web
app generates one key per intended payment and reuses it on retries, including the automatic retry after a token refresh.

**Authentication.**
- **Access token:** a 15-minute JWT, signed with HS256.
- **Refresh token:** valid for 7 days and **rotated on every use**. Only a SHA-256 hash of it is stored. Each token
  belongs to a "family" (the chain of tokens issued from one login). If an already-used refresh token is presented,
  that's treated as theft and the **whole family is revoked**, and the event is logged.
- **Passwords:** BCrypt with cost 12.
- **In the web app:**
  - The access token is kept only in memory.
  - When several requests fail with "token expired" at the same moment, they share **one** refresh call.
  - Open browser tabs take turns refreshing (via the Web Locks API).
  - Without this, two tabs refreshing at once would present the same refresh token twice, which looks like theft
    and would sign the user out everywhere.

**Forwarded headers without spoofing.** Behind nginx, the backend would see nginx's IP. Compose sets
`server.forward-headers-strategy=native`, so Tomcat takes the client IP from `X-Forwarded-For`, but **only when the
request comes from a trusted proxy** (private address ranges), reading the list from the right. nginx, as the edge,
overwrites the header rather than appending what the client sent. `ForwardedHeadersIT` proves both the happy path and
that a client-prepended IP is ignored.

**Audit log.** Written in the **caller's transaction**: if the business change rolls back, so does its audit row, and
an audited action can't commit without its record. Recorded inside the idempotent section, so a replayed request is
not logged twice. Append-only at the database level.

**Schema is owned by Flyway** (`ddl-auto=validate`). Constraints live in the database too: check constraints on
amounts and status combinations, a GiST exclusion constraint so FD rate slabs can't overlap, unique keys, foreign keys.

**Errors** always look the same: `{timestamp, status, error, message, path}` (plus `fieldErrors` for validation),
never a stack trace. Unknown endpoints answer `401` to anonymous callers, so the API's surface isn't revealed.

**Lists** are paginated and sortable everywhere, with a **whitelist** of sort fields per endpoint and a stable
tie-breaker on `id`, and a page-size cap of 100.

**Scheduled jobs** (FD maturity 00:05, EMI collection 06:00, plus token and idempotency-key cleanup). The FD and EMI
jobs settle each item in its own transaction and claim it with `FOR UPDATE SKIP LOCKED`, so two instances can run them
at once without double-processing, and one failing item never blocks the rest. Each item is re-checked under its
lock, so an admin can re-run a job without harm.

---

## Business rules

| Area | Rules |
|---|---|
| Accounts | Savings / current, max 5 per customer; 11-digit numbers with a Luhn check digit; frozen accounts can neither send nor receive. |
| Transfers | Daily limit ₹2,00,000 to other customers; above ₹1,00,000 the transfer is held in `INT-HOLD` until an admin approves (credit beneficiary) or rejects (refund). Own-account transfers are unlimited. |
| Fixed deposits | Rate slabs by tenure (6–60 months, 6.50–7.50%), **+0.50% for senior citizens** (60+), **quarterly compounding**. At maturity: pay out to the linked account, or auto-renew the whole maturity amount (interest capitalised) at the current rate. **Premature withdrawal** earns the booked rate **−1%** for the time actually held. |
| Credit | Mock bureau: score 300–900, derived from the PAN (sandbox PANs with digits 0300–0900 return exactly that score). Bands: Excellent ≥ 750, Good ≥ 700, Fair ≥ 650, Poor below. A missed EMI costs 30 points. |
| Loans | Personal (11%), car (9%), home (8.5%) base rates. Excellent: auto-approved at base rate, up to 20× monthly income. Good: officer review, +1%, 12×. Fair: review, +2.5%, 6×. Poor: rejected. **FOIR** (all EMIs ÷ income) must stay ≤ 50%. |
| EMIs | Reducing-balance EMI, last installment adjusted for rounding; due on the 5th. Auto-debit job; if the balance is short the installment goes **overdue**, a ₹500 late fee applies and the credit score drops; it's collected with the fee on a later run. Status machine: Applied → Under review → Approved → Disbursed ⇄ Overdue → Closed (or Rejected). |

---

## API

Interactive docs: **Swagger UI** at `/swagger-ui.html`. Click *Authorize* and paste the `accessToken` returned by
`/auth/login`. All endpoints are under `/api/v1`. Money-moving POSTs require an `Idempotency-Key` header (any unique string, e.g. a UUID).

| Area | Endpoints |
|---|---|
| Auth | `POST /auth/register` · `/auth/login` · `/auth/refresh` · `/auth/logout` |
| Me | `GET /users/me` · `/users/me/activity` · `/credit/score` |
| Accounts | `GET, POST /accounts` · `GET /accounts/{id}` |
| Transactions | `POST /transactions/deposit` · `/withdraw` · `/transfer` · `GET /transactions` (statement, filterable) · `GET /transactions/{reference}` |
| Fixed deposits | `GET /fds/rates` · `/fds/quote` · `GET, POST /fds` · `GET /fds/{id}` · `/fds/{id}/withdrawal-quote` · `POST /fds/{id}/withdraw` |
| Loans | `GET /loans/products` · `/loans/preview` · `GET, POST /loans` · `GET /loans/{id}` · `/loans/{id}/schedule` · `POST /loans/{id}/accept` |
| Admin | `GET /admin/stats` · users (search, detail, disable/enable) · accounts (search, detail, freeze/unfreeze) · `/admin/transfers/pending` + approve/reject · `/admin/loans` + approve/reject · `PUT` FD and loan rates · run FD-maturity / EMI jobs · `GET /admin/audit-logs` |

Public: `/auth/*`, `/system/info`, `/actuator/health`, the API docs. Everything else needs a token; `/admin/**` and
`/actuator/**` (beyond health) need the ADMIN role.

---

## Local development

Run the database in Docker and the apps natively, with hot reload:

```powershell
docker compose up -d postgres                      # PostgreSQL on localhost:5433

cd backend
./mvnw spring-boot:run                             # API on :8080; reads ../.env

cd ../frontend
npm install
npm run dev                                        # http://localhost:5173, proxies /api to :8080
```

---

## Testing

```bash
cd backend && ./mvnw verify      # unit tests (Surefire, *Test) + integration tests (Failsafe, *IT)
cd frontend && npm test          # Vitest
```

- **Unit tests:** domain logic with no Spring: EMI/compounding math, eligibility policy, status machines,
  idempotency, ledger rules (services tested with Mockito).
- **Integration tests:** the full Spring context against a **real PostgreSQL in Testcontainers** (no H2: the locks,
  `SKIP LOCKED`, triggers and constraints under test are PostgreSQL features). They cover:
  - every flow end to end through HTTP, followed by the ledger invariant checks;
  - **100 parallel transfers**;
  - forwarded-header handling on a real port.
- **Frontend tests:** money parsing, Luhn validation, formatting, and the single-flight token refresh and retry
  (driven by a fake backend).
- **CI** ([.github/workflows/ci.yml](.github/workflows/ci.yml)) runs on every push and pull request:
  1. backend `mvnw verify`;
  2. frontend typecheck, tests and build;
  3. then it builds both Docker images, starts the whole stack with `docker compose --wait` and runs
     [scripts/smoke-test.sh](scripts/smoke-test.sh) against it.

---

## Configuration

All configuration is in `application.yml` with values from environment variables. Locally they come from `.env`,
which both Spring Boot and docker compose read. Secrets have **no defaults**: the app refuses to start without them.

| Variable | Default | Purpose |
|---|---|---|
| `DB_PASSWORD` | *(required)* | PostgreSQL password |
| `JWT_SECRET` | *(required)* | Base64 HMAC key, ≥ 256 bits: `openssl rand -base64 64` |
| `DB_HOST` / `DB_PORT` / `DB_NAME` / `DB_USERNAME` | `localhost` / `5433` / `vaultbank` / `vaultbank` | Database location (compose sets host and port for the container) |
| `WEB_PORT` | `3000` | Port docker compose publishes the app on |
| `SERVER_PORT` | `8080` | Backend port when run directly |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173` | Only needed when the SPA and API are on different origins |
| `FORWARD_HEADERS_STRATEGY` | `none` | `native` behind a reverse proxy (compose sets it) |
| `ADMIN_PASSWORD_HASH` | hash of `Admin@123` | BCrypt hash for the seeded admin. Set it outside `.env` or escape each `$` as `$$`: compose treats `$` as a variable |
| `DEMO_TIME_TRAVEL_ENABLED` | `false` | Lets admins run jobs for a future date. **Demo only** |
| `LOG_LEVEL`, `HEALTH_SHOW_DETAILS`, `BCRYPT_STRENGTH`, `DB_POOL_SIZE` | | Tuning |

Business parameters (limits, rates, penalties, schedules) are under `app.*` in
[application.yml](backend/src/main/resources/application.yml).

---

## Project structure

```
backend/                     Spring Boot API
  src/main/java/com/vaultbank/
    auth/ user/              registration, login, JWT + refresh-token rotation, profile
    account/                 accounts, account numbers, freezing
    transaction/ ledger/     deposits, withdrawals, transfers, review queue, double-entry ledger, idempotency
    fd/                      FD rates, quotes, maturity job, premature withdrawal
    credit/ loan/            mock bureau, eligibility, EMI math, schedules, EMI job
    admin/ audit/            admin console APIs, audit log
    common/                  security, errors, pagination, config, time
  src/main/resources/db/migration/   Flyway V1–V7
  Dockerfile
frontend/                    React SPA
  src/api/                   axios client (token refresh), endpoints, DTO types
  src/pages/ src/components/ customer pages, admin pages (lazy-loaded), UI kit, charts
  nginx/  Dockerfile         production web server + reverse proxy
scripts/smoke-test.sh        end-to-end check of a running stack
docker-compose.yml           postgres + backend + web
render.yaml                  Render Blueprint for the public demo
.github/workflows/ci.yml     CI
```

---

## Before going to production

This is a portfolio project; these are the next steps a real deployment would take:

- **Refresh token in an httpOnly, `Secure`, `SameSite=Strict` cookie** instead of `localStorage`, so JavaScript can
  never read it. The single-origin setup already allows it; today the CSP (`script-src 'self'`) is the main
  defence against XSS.
- **TLS** at nginx or a load balancer, plus HSTS. If a load balancer sits in front of nginx, trust it with nginx's
  `realip` module.
- **Secrets** from a secret manager instead of `.env`. Don't publish the database port.
- **Rate limiting** on login and register (nginx `limit_req` or a gateway).
- **Observability:** Micrometer metrics to Prometheus, structured JSON logs, traces.
- **A real credit bureau** behind the existing `CreditBureauService` interface, and **disable demo time travel**.
