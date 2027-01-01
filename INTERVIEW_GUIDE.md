# SettleFlow — FAANG & Fintech Interview Prep Guide

This guide maps **every single file and design decision** in SettleFlow to the exact follow-up questions interviewers ask at Amazon, Flipkart, Razorpay, Swiggy, and Microsoft.

---

## 1. The 60-Second Elevator Pitch (Memorize This)

> "I built **SettleFlow**, a Splitwise-style expense splitter backed by an ACID transactional wallet engine using Java 21, Spring Boot 3.4, PostgreSQL 16, Redis 7, and React.
>
> Three core engineering problems drove the design:
> 1. **Money safety under concurrency:** All money is stored as `BIGINT` paise (zero floating-point drift). Transfers use **sorted-UUID pessimistic locking (`SELECT ... FOR UPDATE`)** to prevent AB-BA deadlocks, wallet top-ups use **optimistic locking (`@Version`) with bounded retries**, and every wallet mutation enforces **durable PostgreSQL idempotency keys with SHA-256 payload hashing** plus an **immutable double-entry ledger**.
> 2. **Algorithmic efficiency:** Debt simplification uses a **dual max-heap Min-Cash-Flow algorithm** running in `O(E + N log N)` time, guaranteeing at most `N − 1` transfers while verifying the zero-sum invariant.
> 3. **Clean extensibility:** Splits use the **Strategy Pattern** with Spring-injected strategy maps (Open/Closed Principle), and side-effects (Redis cache eviction, notification persistence, audit logs) use the **Observer Pattern** so core transaction code stays clean."

---

## 2. Deep-Dive Q&A (Expected Follow-Ups)

### Q1. Why did you store money as `BIGINT` paise instead of `DOUBLE` or `FLOAT`?
- **Answer:** Binary floating-point (`IEEE 754`) cannot accurately represent base-10 fractions like `0.1` (`0.1 + 0.2 == 0.30000000000000004`). In financial systems, that causes phantom penny drift and broken reconciliation.
- Storing integer minor units (`amount_paise` = ₹1.00 × 100) makes arithmetic exact, faster in CPU/DB, and immune to rounding bugs. We also use `Math.addExact()` to guard against integer overflow.
- **Code reference:** [V1__init_schema.sql](backend/src/main/resources/db/migration/V1__init_schema.sql), [WalletAccount.java](backend/src/main/java/com/settleflow/domain/WalletAccount.java).

### Q2. How do you handle ₹100 split equally among 3 people?
- **Answer:** `10000 / 3 = 3333` with remainder `1`. We distribute the remainder deterministically (+1 paise to the first `remainder` participants): `3334, 3333, 3333`. The sum **always equals exactly 10000 paise** (zero penny loss invariant).
- For percentages (`33.33% / 33.33% / 33.34%`), we compute with `BigDecimal` (never `double`), floor each share, and distribute any leftover paise deterministically.
- **Code reference:** [EqualSplitStrategy.java](backend/src/main/java/com/settleflow/split/strategy/EqualSplitStrategy.java), [PercentageSplitStrategy.java](backend/src/main/java/com/settleflow/split/strategy/PercentageSplitStrategy.java).

### Q3. Why did you use BOTH Pessimistic and Optimistic locking? When do you choose each?
- **Optimistic Locking (`@Version`)** — used in `WalletService.topUp()`:
  - Assumes conflicts are rare. Reads row without holding a DB lock, checks `WHERE version = ?` on update. If another thread updated it first, JPA throws `ObjectOptimisticLockingFailureException` and we retry with exponential backoff in a fresh transaction (`PROPAGATION_REQUIRES_NEW`).
  - Great for **low-contention** operations where you don't want to hold DB locks.
- **Pessimistic Locking (`SELECT ... FOR UPDATE`)** — used in `WalletService.transfer()` and settlements:
  - High-contention hot accounts (e.g., two friends transferring back and forth, or a merchant wallet receiving 50 payments/sec) cause optimistic locking retry storms.
  - Holding a brief row lock serializes concurrent writers cleanly with predictable throughput and zero wasted work.
- **Code reference:** [WalletService.java](backend/src/main/java/com/settleflow/service/WalletService.java), [WalletAccountRepository.java](backend/src/main/java/com/settleflow/repository/WalletAccountRepository.java).

### Q4. How do you prevent deadlocks when A transfers to B at the exact same moment B transfers to A?
- **Answer:** Classic AB-BA deadlock:
  - Thread 1 locks `A`, waits for `B`.
  - Thread 2 locks `B`, waits for `A`.
- **Fix (Lock Ordering):** We ALWAYS acquire locks in **deterministic sorted UUID order** (`min(fromUserId, toUserId)` first, then `max`). Both threads lock `A` first, then `B`. One waits cleanly until the other commits — **mathematically impossible to form a cycle in the wait-for graph**.
- Verified by our 50-thread opposing transfer JUnit test and 100-VU k6 benchmark.

### Q5. Why store Idempotency-Keys in PostgreSQL instead of only in Redis?
- **Answer:** Redis is great for caching and fast lookups, **not** as the sole durability guarantee for financial idempotency:
  - If Redis restarts, evicts a key under memory pressure, or loses a write during failover, a retry could **double-charge the user**.
  - By putting `UNIQUE(idempotency_key)` inside PostgreSQL in the **exact same ACID transaction** that debits the wallet and writes ledger entries, idempotency is atomic and durable.
- **Bonus detail:** We also store `request_hash` (SHA-256 of the canonical payload). If a client reuses an `Idempotency-Key` with a **different amount or recipient**, we return **HTTP `422 Unprocessable Entity`** instead of silently replaying the wrong transaction (matches Stripe/Razorpay API design!).
- **Code reference:** [WalletService.java](backend/src/main/java/com/settleflow/service/WalletService.java), [RequestHasher.java](backend/src/main/java/com/settleflow/service/RequestHasher.java).

### Q6. Is your Min-Cash-Flow greedy max-heap algorithm ALWAYS globally optimal?
- **Strong senior-level answer:** "No — and that's a great subtlety! Finding the **absolute minimum** number of transactions when you can cancel arbitrary subsets whose balances sum to zero is **NP-Complete** (reducible from Subset-Sum). For example, if balances are `[-5, -5, -4, +6, +8]` there can be tighter subgroup partitions.
- However, the greedy two max-heap algorithm guarantees **at most `N − 1` transactions**, runs in **`O(N log N)`** time, always preserves every user's exact net balance, and handles real-world groups of any size in microseconds. In interviews I'd also mention the optimization: first cancel exact opposite pairs (`+X` and `-X`) in `O(N)` before running the heap!"
- **Code reference:** [MinCashFlowService.java](backend/src/main/java/com/settleflow/algorithm/MinCashFlowService.java).

### Q7. How does Redis stay consistent when a new expense or settlement happens?
- **Answer:** **Cache-Aside + Event-Driven Invalidation.**
  1. `GET /api/groups/{id}/debts` checks Redis (`settleflow:group:{id}:debts`). On miss, computes via Min-Cash-Flow, caches with 5-min TTL, and returns `X-Cache: MISS`. Subsequent reads return `X-Cache: HIT`.
  2. When an expense or settlement is created, `DomainEventPublisher` broadcasts `ExpenseCreatedEvent` / `SettlementCompletedEvent`. `CacheInvalidationObserver` deletes the Redis key immediately.
  3. **Fail-open resilience:** If Redis goes down, `GroupCacheService` catches exceptions, logs a warning, and falls back to PostgreSQL so reads never fail.

### Q8. How would you scale SettleFlow to 10,000 TPS?
- **Read scaling:** PostgreSQL read replicas for ledger/expense history + Redis Cluster for debt graphs.
- **Write scaling / Hot wallets:** Partition/shard wallets by `user_id` hash; for ultra-hot merchant wallets (like Swiggy/Razorpay pool accounts), use **wallet sharding (N sub-accounts per merchant)** and aggregate reads asynchronously.
- **Reliable events (Outbox Pattern):** Replace in-process `DomainEventPublisher` with a **Transactional Outbox table + Debezium/Kafka** so notifications and analytics are guaranteed at-least-once even if the JVM crashes right after DB commit!
- **Async double-entry reconciliation:** Nightly Spark/SQL job verifying `SUM(CREDIT) - SUM(DEBIT) == wallet.balance_paise` across every single wallet.

### Q9. Why does `WalletService` use `TransactionTemplate` with `PROPAGATION_REQUIRES_NEW` instead of `@Transactional`?
- **Answer:** Classic Spring trap! Calling a `@Transactional` method inside the same class (`this.method()`) bypasses the Spring AOP proxy. And when retrying after an `ObjectOptimisticLockingFailureException` or `DataIntegrityViolationException`, PostgreSQL marks the current transaction as **aborted/rollback-only**. Using `TransactionTemplate` with `PROPAGATION_REQUIRES_NEW` guarantees **every retry and duplicate-key lookup runs in a genuinely fresh DB transaction** with a clean connection snapshot.

---

## 3. Live Demo Flow for Interviews (3 Minutes)

1. Open **Groups & Debts** → show **Goa Weekend Trip** SVG graph: Before vs After Min-Cash-Flow reduction. Click **Test Cache** twice to watch `X-Cache: MISS` flip to `HIT`.
2. Click **Add Expense** → switch `EQUAL` → `EXACT` → `PERCENTAGE` to show live Strategy Pattern calculation and paise remainder distribution. Save and note Redis cache invalidates automatically.
3. Open **Wallet & Ledger** → click **Simulate Double-Click (2× Parallel)** → show HTTP 200 `Fresh Debit` vs HTTP 200 `Idempotent Replay` with identical `transactionId` and single balance deduction.
4. Open **Concurrency Lab** → run **50× or 100× Idempotency Storm** live → verify **0 race conditions** and exact system-wide money conservation!
5. Mention Swagger UI (`/swagger-ui/index.html`) and show `WalletConcurrencyIntegrationTest.java` + `load-tests/`.
