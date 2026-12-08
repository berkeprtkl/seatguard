# SeatGuard — High-Traffic Flash-Sale Seat Booking Engine

**SeatGuard** is a full-stack reference architecture demonstrating how to prevent **Double Booking** and **Lost Updates** under extreme flash-sale concurrency (e.g., concert or cinema ticket drops) using **pure relational ACID guarantees (PostgreSQL) and core Java concurrency**—deliberately avoiding external distributed caches or brokers like Redis or Kafka.

---

## 1. Purpose & Engineering Goals

When 50+ users click the exact same seat within the same millisecond, naive `check-then-act` logic fails even inside `@Transactional` blocks under `READ COMMITTED` isolation. SeatGuard was built to empirically demonstrate this failure and solve it end-to-end through four engineering pillars:

1. **Strict Seat State Machine:** Enforces deterministic transitions (`AVAILABLE -> LOCKED -> BOOKED`, or `LOCKED -> AVAILABLE` upon timeout).
2. **Concurrency Control Benchmark:** Side-by-side implementation and 50-thread `CountDownLatch` testing of **Naive (Unlocked)**, **Optimistic (`@Version`)**, and **Pessimistic (`SELECT ... FOR UPDATE`)** strategies.
3. **Lock Expiration without Contention:** Background `@Scheduled` cleanup using PostgreSQL `FOR UPDATE SKIP LOCKED` so active payment confirmations are never blocked or corrupted.
4. **Idempotent Payment & Locking (`Idempotency-Key`):** Prevents duplicate tickets or false `409 Conflict` errors during network drops or rapid double-clicks.

---

## 2. Tech Stack

| Layer | Technologies |
| :--- | :--- |
| **Backend** | Java 21+, Spring Boot 3.4 (Spring Web, Spring Data JPA / Hibernate 6, Validation, Scheduling) |
| **Database** | PostgreSQL 16 (Docker Compose), HikariCP Connection Pool, explicit `schema.sql` + `ddl-auto: validate` |
| **Frontend** | React 19, TypeScript, Vite 6, CSS Custom Properties (Dark/Light Theme & TR/EN i18n) |
| **Testing** | JUnit 5, Spring Boot Integration Tests, `MockMvc`, `ExecutorService` & `CountDownLatch` race harnesses |

---

## 3. Architecture & Database Schema

### Relational Schema (`events`, `seats`, `bookings`)
* **`events`**: Stores concert/event metadata (`id`, `name`, `event_date`, `created_at`).
* **`seats`**: Core concurrency table (`id`, `event_id`, `seat_number`, `price`, `status`, `locked_by`, `locked_until`, `version`).
  * `UNIQUE (event_id, seat_number)` prevents duplicate seat definitions.
  * `INDEX (status, locked_until)` accelerates background expiration scans.
* **`bookings`**: Audit and ticket ledger (`id`, `seat_id`, `user_id`, `status`, `idempotency_key`, `confirm_idempotency_key`, `created_at`, `confirmed_at`).

### Seat State Machine
```text
                [1. Lock Seat (+5m TTL)]
  AVAILABLE ──────────────────────────────► LOCKED (PENDING booking)
      ▲                                        │
      │ [2b. TTL Expired (@Scheduled)]         │ [2a. Payment Confirmed]
      └────────────────────────────────────────▼
                                            BOOKED (CONFIRMED booking - immutable)
```

---

## 4. Core Concurrency & Reliability Mechanisms

### A. Pessimistic vs. Optimistic vs. Naive Locking (50-Thread Flash-Sale)
Using three `CountDownLatch` barriers (`readyLatch`, `startGate`, `doneLatch`), 50 worker threads are released at the exact same nanosecond against a single seat:

| Strategy | SQL Mechanism | 50-User Outcome | Trade-off Analysis |
| :--- | :--- | :--- | :--- |
| **Naive** | Plain `SELECT` + unguarded `UPDATE` | **7–11 Winners (Bug!)** | Classic race window: multiple threads read `AVAILABLE`, insert multiple `bookings`, and overwrite `locked_by` (*Lost Update*). |
| **Optimistic** | `UPDATE seats ... WHERE id=? AND version=?` | **1 Winner / 49 Rejected** | Zero DB lock waiting during reads; simultaneous writers fail fast with `ObjectOptimisticLockingFailureException` and roll back. Best for low-to-medium contention. |
| **Pessimistic** | `SELECT ... FROM seats WHERE id=? FOR UPDATE` | **1 Winner / 49 Rejected** | Acquires a PostgreSQL row-level exclusive lock upfront. Queued threads read the fresh `LOCKED` state after commit and exit cleanly. Best for hot-spot single-seat contention when transactions stay short. |

> **Transaction Boundary Rule:** Locking transactions perform zero external I/O; payment confirmation runs in a separate request while the seat is already `LOCKED`, protecting HikariCP from pool exhaustion. Hall resets lock rows in canonical `ORDER BY id ASC` order to eliminate multi-row deadlocks.

### B. Conflict-Free Expiration (`FOR UPDATE SKIP LOCKED`)
`SeatLockCleanupScheduler` runs periodically to reclaim abandoned `LOCKED` seats where `locked_until < NOW()`. By querying with `FOR UPDATE SKIP LOCKED`, any seat row currently locked by an in-flight `confirmBooking` transaction is skipped without blocking, preventing race conditions at the expiration boundary.

### C. Double-Checked Idempotency (`Idempotency-Key` Header)
`POST /api/seats/{seatId}/confirm` requires an `Idempotency-Key` HTTP header:
1. **Pre-Lock Fast Check:** Replays after network retries immediately return the original `200 OK` `BookingResponse` without acquiring row locks.
2. **Post-Lock Check:** Under `SELECT ... FOR UPDATE`, a second lookup catches simultaneous multi-click races from the same user so every duplicate request receives `200 OK` with the same `bookingId` instead of `409 Conflict`.
3. **Key Misuse Guard:** Reusing an existing `Idempotency-Key` for a different `seatId` or `userId` is rejected with `422 Unprocessable Entity`.

---

## 5. Interactive Frontend & Attack Simulator

The React + TypeScript interface provides:
* **Live 40-Seat Hall Map (`A1`–`E8`):** Color-coded **Green** (`AVAILABLE`), pulsing **Yellow** with live `MM:SS` countdown (`LOCKED`), and **Red** (`BOOKED`) tiles, auto-synced with backend `@Scheduled` expirations.
* **50-Concurrent-User Attack Lab:** Switch between `PESSIMISTIC`, `OPTIMISTIC`, and `NAIVE` modes and fire 50 simultaneous JVM threads at any selected seat, displaying real-time winner/rejection counts, `@Version` conflicts, DB row counts, and latency (`ms`).
* **Idempotency & Fast-Expiry Controls:** 15-second lock demo toggle, multi-user switcher, one-click hall reset, idempotent payment replay button, **Dark/Light theme**, and **TR/EN localization**.

---

## 6. REST API Reference

| Method | Endpoint | Description |
| :--- | :--- | :--- |
| `GET` | `/api/events` | List available events |
| `GET` | `/api/events/{eventId}/seats` | List seats and live lock states for an event |
| `POST` | `/api/events/{eventId}/reset` | Reset all seats of an event back to `AVAILABLE` |
| `POST` | `/api/seats/{seatId}/lock?strategy=PESSIMISTIC` | Temporarily lock a seat (`PESSIMISTIC`, `OPTIMISTIC`, `NAIVE`) |
| `POST` | `/api/seats/{seatId}/confirm` | Confirm payment (`Idempotency-Key` header required) |
| `POST` | `/api/seats/{seatId}/simulate-attack?users=50&strategy=...` | Run a 50-thread `CountDownLatch` flash-sale attack on a seat |

---

## 7. Quick Start

### Prerequisites
* Docker Desktop, JDK 21+ (tested on JDK 25), Maven 3.9+, Node.js 20+

### 1. Start PostgreSQL (Host Port `5433`)
```bash
docker compose up -d
```

### 2. Run Backend Integration & Concurrency Tests
```bash
cd backend
mvn test
```

### 3. Start Backend (`http://localhost:8080`) & Frontend (`http://localhost:5173`)
```bash
# Terminal 1 - Spring Boot API
cd backend
mvn spring-boot:run

# Terminal 2 - React + Vite UI
cd frontend
npm install
npm run dev
```
