# SettleFlow — Expense Splitter & Transactional Wallet Engine

[![CI](https://github.com/Ravi9152/settleflow/actions/workflows/ci.yml/badge.svg)](https://github.com/Ravi9152/settleflow/actions/workflows/ci.yml)
![License: MIT](https://img.shields.io/badge/License-MIT-0f766e.svg)

**Author:** Ravi Patel · **Live Demo:** [settleflow-184250441778.asia-southeast1.run.app](https://settleflow-184250441778.asia-southeast1.run.app) · **Source:** [github.com/Ravi9152/settleflow](https://github.com/Ravi9152/settleflow)

> **Live Demo vs Repository Architecture:**
> - **This repository** contains the full flagship backend stack: **Java 21 + Spring Boot 3.4 + PostgreSQL 16 + Redis 7 + Flyway + Docker Compose + k6 + React 19** (run locally with `docker compose up --build`).
> - **The hosted live URL** above is a lightweight serverless **Cloud Run preview** (Node.js + Express 5 + Firestore + zero-login Guest Sandbox) so recruiters can test every core flow — Min-Cash-Flow graph, exact paise splits, double-click idempotency, HTTP 422 payload mismatch, and concurrency storm — in 30 seconds with zero setup or billing.

A flagship, production-style full-stack fintech engineering project built with **Java 21**, **Spring Boot 3.4**, **PostgreSQL 16**, **Redis 7**, **Flyway**, **Docker**, **k6**, and **React 19 + TypeScript**.

Designed to showcase real-world backend engineering, Low-Level Design (LLD), DSA in production, and high-concurrency financial safety.

> Studying for interviews? Read **[INTERVIEW_GUIDE.md](INTERVIEW_GUIDE.md)** for the 60-second pitch, deep-dive Q&A, trade-offs, and 3-minute live demo script.

---

## Architecture Overview

```mermaid
flowchart LR
    UI["React 19 + TypeScript UI\n(Nginx Reverse Proxy :3000)"]
    API["Spring Boot 3.4 REST API\n(JWT Auth + OpenAPI :8080)"]
    STRAT["Strategy Pattern\n(Equal / Exact / Percentage)"]
    MCF["Min-Cash-Flow Engine\n(Dual Max-Heap O(N log N))"]
    WALLET["Transactional Wallet Engine\n(Pessimistic + Optimistic Lock\n+ Idempotency + Double-Entry Ledger)"]
    OBS["Observer Pattern\n(Audit · Notifications · Cache Evict)"]
    PG[("PostgreSQL 16\n(Flyway Migrations\nBIGINT Paise)")]
    REDIS[("Redis 7\n(Cache-Aside\nX-Cache: HIT|MISS)")]

    UI --> API
    API --> STRAT
    API --> MCF
    API --> WALLET
    WALLET --> PG
    STRAT --> PG
    MCF --> REDIS
    MCF --> PG
    WALLET --> OBS
    STRAT --> OBS
    OBS --> REDIS
    OBS --> PG
```

---

## Core Engineering Highlights

| Pillar | Implementation | Where to Look |
| :--- | :--- | :--- |
| **Zero Float Drift** | All monetary values stored as integer `BIGINT amount_paise` with `Math.addExact()` overflow guards and `CHECK (balance_paise >= 0)` | [V1__init_schema.sql](backend/src/main/resources/db/migration/V1__init_schema.sql) |
| **Deadlock-Free Transfers** | `SELECT ... FOR UPDATE` pessimistic write locks acquired in **deterministic sorted UUID order** | [WalletService.java](backend/src/main/java/com/settleflow/service/WalletService.java) |
| **Optimistic Locking** | Wallet top-ups guarded by JPA `@Version` with bounded exponential backoff retries in `REQUIRES_NEW` transactions | [WalletAccount.java](backend/src/main/java/com/settleflow/domain/WalletAccount.java) |
| **Durable Idempotency** | `UNIQUE(idempotency_key)` + SHA-256 request hash in PostgreSQL; exact replay (`X-Idempotency-Replay: true`) or `HTTP 422` on payload mismatch | [RequestHasher.java](backend/src/main/java/com/settleflow/service/RequestHasher.java) |
| **Double-Entry Ledger** | Append-only `ledger_entries` writing paired `DEBIT` & `CREDIT` rows with running `balance_after_paise` | [LedgerEntry.java](backend/src/main/java/com/settleflow/domain/LedgerEntry.java) |
| **DSA in Production** | Dual max-heap **Min-Cash-Flow** algorithm (`O(E + N log N)` time, `O(N)` space, `≤ N − 1` transfers, zero-sum check) | [MinCashFlowService.java](backend/src/main/java/com/settleflow/algorithm/MinCashFlowService.java) |
| **Strategy Pattern (LLD)** | Spring-injected `SplitStrategyFactory` map (`EQUAL` / `EXACT` / `PERCENTAGE`) with deterministic paise remainder allocation | [split/strategy/](backend/src/main/java/com/settleflow/split/strategy/) |
| **Observer Pattern (LLD)** | Sealed `DomainEvent` records broadcast to `CacheInvalidationObserver`, `NotificationPersistenceObserver`, and `AuditLogObserver` | [observer/](backend/src/main/java/com/settleflow/observer/) |
| **Redis Cache-Aside** | Caches simplified debt graphs with fail-open resilience, TTL, `X-Cache: HIT|MISS` headers, and automatic invalidation | [GroupCacheService.java](backend/src/main/java/com/settleflow/cache/GroupCacheService.java) |

---

## Verified Benchmark & Test Results

All metrics below were measured live against **PostgreSQL 16 + Redis 7 + Spring Boot 3.4** using `grafana/k6` and JUnit 5:

### k6 Load Tests (`load-tests/`)

| Benchmark | Load | Result | Latency | Invariant Verified |
| :--- | :--- | :--- | :--- | :--- |
| **Idempotency Storm** (same `Idempotency-Key`) | 100 concurrent VUs | **100/100 HTTP 200** (0% failed, 186.5 req/s) | avg 352.75 ms · p95 449.82 ms | Balance delta: **-5,000 paise** (exact 1 debit for 100 identical requests!) |
| **Opposing Transfers** (50 `A→B` + 50 `B→A`) | 100 concurrent VUs | **100/100 HTTP 200** (0 deadlocks, 0% failed) | avg 1.64 s · p95 2.06 s | System wallet sum: **7,850,000 → 7,850,000 paise** (**Δ = 0**, 0 race conditions) |
| **Redis Cache-Aside Reads** (`/debts`) | 50 VUs × 10 s | **8,523 requests** (**848.4 req/s**, **100% cache HIT**) | min 6.03 ms · p50 53 ms · p95 109.7 ms | 17,046 / 17,046 checks passed |

### Min-Cash-Flow Simplification (Seeded Groups)

- **Goa Weekend Trip:** `6` raw pairwise debts → **`3` simplified transfers** (**50.0% reduction**)
- **Indiranagar Flatmates:** `3` raw pairwise debts → **`2` simplified transfers** (**33.3% reduction**)

### Automated Unit & Concurrency Tests (`15/15 Passing`)

- `SplitStrategyTest` (5 tests) — deterministic remainder allocation (₹100 / 3 → ₹33.34, ₹33.33, ₹33.33), exact sum checks, `BigDecimal` repeating percentages, duplicate participant rejection.
- `MinCashFlowServiceTest` (4 tests) — circular debt cancellation (100% reduction), complex 5-node net balance conservation, zero-sum violation guard, empty group edge case.
- `ObserverPatternTest` (1 test) — event broadcast and downstream failure isolation.
- `WalletConcurrencyIntegrationTest` (5 tests) — idempotency replay, HTTP 422 payload mismatch, 20-thread idempotency storm (1 debit), 50-thread opposing transfer deadlock freedom, 10-thread overdraft protection (₹1,000 balance / 10× ₹400 → exactly 2 succeed, 8 fail, final ₹200).

---

## Quick Start (One Command)

```bash
docker compose up --build
```

Services:
- **React UI:** `http://localhost:3000`
- **Spring Boot API:** `http://localhost:8080`
- **Swagger / OpenAPI:** `http://localhost:8080/swagger-ui.html`
- **Actuator Health:** `http://localhost:8080/actuator/health`

### Seeded Demo Accounts (password: `password123`)
- `aarav@settleflow.dev` — Aarav Sharma (₹25,000 opening wallet)
- `priya@settleflow.dev` — Priya Nair (₹18,500 opening wallet)
- `rohan@settleflow.dev` — Rohan Mehta (₹14,000 opening wallet)
- `meera@settleflow.dev` — Meera Kulkarni (₹21,000 opening wallet)

### Run Tests Locally

```bash
# Backend unit + concurrency integration tests (15/15)
cd backend && mvn test

# Frontend TypeScript check + production build
cd frontend && npm install && npm run build

# Full k6 load test suite against running Docker Compose stack
cd load-tests && ./run-benchmarks.sh
```

---

## Ready-to-Copy Resume Bullet Points

> **SettleFlow — Expense Splitter & Transactional Wallet Engine** | *Java 21, Spring Boot, PostgreSQL, Redis, React, Docker, k6*
> - Engineered an ACID double-entry wallet engine in `BIGINT` paise using sorted-UUID pessimistic locking (`SELECT FOR UPDATE`), optimistic `@Version` retries, and SHA-256 `Idempotency-Key` deduplication (HTTP 422 on payload mismatch).
> - Implemented a dual max-heap Min-Cash-Flow debt simplification algorithm (`O(E + N log N)`), reducing group settlement transfers by **50%** (6 → 3 edges on sample Goa trip) while enforcing zero-sum balance invariants.
> - Architected clean LLD using **Strategy Pattern** (Equal/Exact/Percentage splits with deterministic paise remainder distribution) and **Observer Pattern** (audit logs, persisted notifications, and event-driven Redis cache invalidation).
> - Load-tested with **k6** across **100 concurrent VUs**: achieved **100% success / 0 race conditions / 0 deadlocks** on opposing transfers and idempotency storms (exact single debit across 100 duplicate requests), and **848 req/s (p50 53 ms, 100% cache HIT)** on Redis-backed debt reads.
