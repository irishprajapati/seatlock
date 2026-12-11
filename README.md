# SeatLock

Event ticket booking REST API whose one hard promise is: **a seat is never sold twice**, even when
fifty people click it in the same millisecond.

- Java 21 · Spring Boot 4.1.3 · Maven
- Spring Web MVC · Spring Data JPA · Bean Validation · Spring Security (stateless JWT) · Actuator
- PostgreSQL 17 · Flyway · Hibernate `ddl-auto=validate`
- springdoc-openapi 3.1 (Swagger UI), JUnit 5 + Testcontainers (real PostgreSQL, no H2)

---

## 1. The problem

Ticketing has one genuinely hard part, and it is not CRUD. It is this race:

```
T1: SELECT seat 42 -> AVAILABLE
T2: SELECT seat 42 -> AVAILABLE
T1: UPDATE seat 42 -> BOOKED
T2: UPDATE seat 42 -> BOOKED     <-- the seat is now sold twice
```

A "check then act" like the one above is correct only by luck. SeatLock makes the check and the
write happen **inside one database transaction that holds a row lock on exactly the seats it is
about to touch**, so the second request observes the first one's result instead of a stale snapshot.

Around that core live the ordinary requirements: accounts with roles, admin-created events with
generated seat grids, public browsing, five-minute holds, idempotent confirmation, cancellation, and
a scheduled job that releases abandoned holds.

## 2. Architecture

```mermaid
flowchart TB
    Client[Client<br/>browser / curl / mobile]

    subgraph App["Spring Boot application"]
        direction TB
        Sec["Security filter chain<br/>JWT decode · stateless · no session"]
        Ctl["Controllers<br/>@RestController · DTOs only"]
        Svc["Services<br/>@Transactional boundaries"]
        Repo["Repositories<br/>Spring Data JPA"]
        Sch["ExpiredHoldSweeper<br/>@Scheduled fixedDelay"]
        Exh["GlobalExceptionHandler<br/>ProblemDetail 400/401/403/404/409"]
        Sec --> Ctl --> Svc --> Repo
        Sch --> Svc
        Ctl -.exceptions.-> Exh
    end

    Repo -->|"SQL, SELECT ... FOR UPDATE"| DB[(PostgreSQL 17)]
    Fly["Flyway V1<br/>schema is owned here"] --> DB
    DB --- Ctn["docker compose<br/>host port 5433"]
```

### Holding a seat

```mermaid
sequenceDiagram
    autonumber
    participant U as User
    participant H as Hold endpoint
    participant T as Transaction
    participant DB as PostgreSQL

    U->>H: POST /api/v1/events/7/holds {"seatIds":[41,42]}
    H->>T: bookingService.hold(...)
    T->>DB: SELECT * FROM seats WHERE event_id=7 AND id IN (41,42) ORDER BY id FOR UPDATE
    Note over DB: rows 41 and 42 are now locked,<br/>in that order, until commit
    T->>T: are they AVAILABLE, or HELD with an expired hold?
    alt any seat really taken
        T-->>H: throw 409
        Note over T,DB: rollback - no seat was touched
    else all free
        T->>DB: INSERT bookings (HELD) + booking_seats (active=true)
        T->>DB: UPDATE seats SET status='HELD'
        T-->>H: 201 + booking
    end
```

## 3. Data model

```mermaid
erDiagram
    users ||--o{ events : "creates (admin)"
    users ||--o{ bookings : owns
    events ||--o{ seats : "has row_count x seats_per_row"
    events ||--o{ bookings : "is booked by"
    bookings ||--o{ booking_seats : contains
    seats ||--o{ booking_seats : "appears in"

    users {
        bigint id PK
        varchar email UK
        varchar password_hash
        varchar role
    }
    events {
        bigint id PK
        varchar name
        varchar venue
        timestamptz starts_at
        integer row_count
        integer seats_per_row
        numeric price
    }
    seats {
        bigint id PK
        bigint event_id FK
        integer seat_row
        integer seat_number
        varchar status "AVAILABLE|HELD|BOOKED"
    }
    bookings {
        bigint id PK
        bigint user_id FK
        bigint event_id FK
        varchar status "HELD|CONFIRMED|CANCELLED|EXPIRED"
        numeric total_amount
        timestamptz expires_at
    }
    booking_seats {
        bigint booking_id FK
        bigint seat_id FK
        boolean active "current owner?"
    }
```

Constraints that carry real weight:

| Constraint | Why |
|---|---|
| `UNIQUE (event_id, seat_row, seat_number)` | an event cannot have two "row 3, seat 7" |
| `UNIQUE INDEX (seat_id) WHERE active` | **a seat can have at most one live owner**, enforced by PostgreSQL, not by hope |
| `CHECK (expires_at > created_at)` | a hold can never be born expired |
| `CHECK (status IN (...))` | no typo ever becomes a status |
| `INDEX (expires_at) WHERE status='HELD'` | the sweeper scans only live holds |
| `INDEX (event_id, status)` | the seat map aggregates per event |
| `INDEX (user_id, created_at DESC)` | "my bookings", newest first |

A hold and a booking are **the same row**: a hold is simply `status='HELD'`. That is what makes
confirming idempotent — the second call loads the row, sees `CONFIRMED`, and returns it unchanged.

## 4. Why this locking approach

Four strategies were on the table. This is why the others lost.

**1. Optimistic locking (`@Version`) + retry.** Great for rare conflicts, terrible here. Fifty users
fighting over one seat means 49 retries each, and a retry loop that eventually gives up is exactly
the "check then act" bug with extra steps. Under contention, pessimistic is simply cheaper.

**2. `UPDATE ... WHERE status='AVAILABLE'` and check the row count.** Atomic for one seat, but a
multi-seat hold needs several statements, and any partial application must be undone by hand — the
"all seats or none" rule stops being a guarantee and becomes a convention.

**3. Distributed lock (Redis/Redlock).** Adds a second system whose failure modes (lock expiry,
clock skew, split brain) are harder to reason about than the database that already stores the data.
PostgreSQL *is* the shared point of truth; it can serialise for us.

**4. `SERIALIZABLE` isolation.** Correct, but it converts every conflict into a serialization
failure the application must retry, and it is heavier than needed. Row locks are precise.

What SeatLock does instead:

- **`SELECT ... FOR UPDATE` in ascending id order.** The lock is scoped to the requested seats and
  held for the rest of the transaction. The ordering is not cosmetic: two transactions locking
  `{41,42}` and `{42,41}` can each hold one row and wait for the other forever. A single global
  order removes that whole class of deadlock. *(Written as native SQL because Hibernate's
  `PESSIMISTIC_WRITE` emits `FOR NO KEY UPDATE` on PostgreSQL, which does not conflict with the
  `FOR KEY SHARE` taken by foreign-key checks — `FOR UPDATE` is the stronger, explicit promise.)*
- **All or none** by construction: nothing is written until every requested seat has been inspected
  under its lock, and any refusal throws, rolling the whole transaction back.
- **One lock order everywhere**: booking row → seats ascending → `booking_seats`. A new hold joins at
  step 2 and never locks an existing booking row, so it cannot close a wait cycle with confirm,
  cancel or the sweeper.
- **Ownership is `booking_seats.active`, not `seats.status`.** Status is a cache for the UI; the
  active row is the truth. This is what lets an expired hold be reclaimed, expired, cancelled and
  swept concurrently without any of them freeing a seat that somebody else now legitimately holds.
- **Expiry is enforced on read, not by the clock of a background job.** Confirm re-checks
  `expires_at` on the *locked* row, so a hold the sweeper has not reached yet still cannot be
  confirmed. The sweeper is a tidy-up, never a correctness dependency.
- **A partial unique index is the last line of defence.** If application logic were ever wrong,
  PostgreSQL rejects the second active owner instead of overselling silently.

### The three-way race, worked through

An expired hold `A`, a new hold `B` reclaiming the same seat, and the sweeper all meet:

1. `B` locks the seat, sees `HELD` with an expired `A`, flips `A`'s `booking_seats` row to
   `active=false` (under the lock) and inserts its own. Ownership moved inside one transaction.
2. The sweeper later locks `A`, re-checks that `A` is still an expired hold, locks the seats, then
   **re-reads ownership while holding the locks**. `A` no longer owns the seat, so the seat is not
   released. `A` becomes `EXPIRED`, `B` keeps the seat.
3. `A`'s owner clicks confirm at any point: the deadline check on the locked row returns 409,
   whether or not the sweep happened.

## 5. Run it

```bash
cp .env.example .env          # then set JWT_SECRET and ADMIN_PASSWORD
# JWT_SECRET: openssl rand -base64 48

docker compose up -d --wait   # PostgreSQL 17 on host port 5433
set -a; . ./.env; set +a      # Spring does not read .env by itself
mvn spring-boot:run
```

- API: <http://localhost:8080>
- Swagger UI: <http://localhost:8080/swagger-ui.html>
- Health: <http://localhost:8080/actuator/health>

Flyway migrates on startup; Hibernate only *validates* the mapping. If an entity and the schema ever
disagree, the application refuses to start rather than corrupt data.

### Environment variables

| Variable | Default | Purpose |
|---|---|---|
| `DB_HOST` / `DB_PORT` | `localhost` / `5433` | PostgreSQL address (5433 avoids a locally installed Postgres) |
| `DB_NAME` / `DB_USER` / `DB_PASSWORD` | `seatlock` | database and credentials |
| `DB_POOL_SIZE` | `20` | Hikari pool size |
| `PORT` | `8080` | HTTP port |
| `JWT_SECRET` | *(required)* | HS256 key, ≥ 32 bytes; the app refuses to start without it |
| `JWT_ISSUER` / `JWT_TTL` | `seatlock` / `PT15M` | token issuer and lifetime |
| `HOLD_TTL` | `PT5M` | how long a hold lives |
| `MAX_SEATS_PER_HOLD` | `6` | per-request seat limit |
| `HOLD_SWEEP_INTERVAL` | `PT30S` | sweeper delay after the previous run |
| `HOLD_SWEEPER_ENABLED` | `true` | disable in tests / single-purpose replicas |
| `ADMIN_EMAIL` / `ADMIN_PASSWORD` | *(empty)* | admin created at startup if absent |

Everything is read from the environment; `.env` is git-ignored and no secret is committed.

## 6. API

| Method | Path | Auth | Description |
|---|---|---|---|
| POST | `/api/v1/auth/register` | public | create a USER account |
| POST | `/api/v1/auth/login` | public | returns `{accessToken, tokenType, expiresIn, user}` |
| GET | `/api/v1/auth/me` | user | the authenticated account |
| GET | `/api/v1/events?page=0&size=20` | public | upcoming events, soonest first |
| GET | `/api/v1/events/{id}/seats` | public | seat map grouped by row + availability counts |
| POST | `/api/v1/admin/events` | admin | create event, seats generated automatically |
| POST | `/api/v1/events/{id}/holds` | user | hold 1–6 seats for `HOLD_TTL` |
| POST | `/api/v1/bookings/{id}/confirm` | owner | confirm a hold (idempotent) |
| DELETE | `/api/v1/bookings/{id}` | owner | cancel a hold |
| GET | `/api/v1/bookings?page=0&size=20` | user | my bookings, newest first |

Errors are always RFC 9457 `application/problem+json`; validation failures add an `errors` map.

### Walkthrough

```bash
BASE=http://localhost:8080

# admin logs in, creates an event (10 rows x 12 seats = 120 seats generated)
TOKEN=$(curl -s -X POST $BASE/api/v1/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"admin@seatlock.example","password":"<ADMIN_PASSWORD>"}' | jq -r .accessToken)

curl -s -X POST $BASE/api/v1/admin/events -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"name":"Midnight Jazz","venue":"Blue Note Hall","startsAt":"2027-06-01T19:30:00Z",
       "rows":10,"seatsPerRow":12,"price":49.50}'

# anyone can browse
curl -s "$BASE/api/v1/events?page=0&size=5" | jq
curl -s "$BASE/api/v1/events/1/seats" | jq '.availableSeats'

# a user holds two seats, then confirms
curl -s -X POST $BASE/api/v1/events/1/holds -H "Authorization: Bearer $USER" \
  -H 'Content-Type: application/json' -d '{"seatIds":[1,2]}'
curl -s -X POST $BASE/api/v1/bookings/1/confirm -H "Authorization: Bearer $USER"
```

## 6b. Frontend (React + Vite + TypeScript)

```bash
cd frontend
npm install
npm run dev      # http://127.0.0.1:5173
```

The dev server proxies `/api` to `http://127.0.0.1:8081`, so the browser only ever talks to one
origin and the backend needs no CORS configuration. Start the backend first.

Screens:

| Screen | What it does |
|---|---|
| Sign in / Create account | `POST /auth/login`, `/auth/register`; the JWT is kept in `localStorage` and validated on reload with `GET /auth/me` |
| Events | paginated public listing |
| Seat map | colour-coded grid, pick up to 6 seats, hold, live countdown, confirm or release |
| New event | admin only (hidden for `USER`); posts to `/api/v1/admin/events`, server generates the seats, 403 is still enforced server-side |
| My bookings | own bookings with status, countdown for live holds, confirm/release |

A 409 from a hold means somebody else won the seat: the map reloads so the grid shows the truth
instead of a stale `AVAILABLE`. `npm run build` runs `tsc --noEmit` and a production Vite build.

## 7. Tests

```bash
mvn test        # needs a running Docker daemon (Testcontainers)
```

| Test | Proves |
|---|---|
| `SeatHoldConcurrencyTest` | 50 threads, one seat, released simultaneously behind a latch: **exactly 1** hold succeeds, 49 get 409, zero deadlocks, and the database has exactly one active owner |
| `HoldExpiryTest` | an expired hold cannot be confirmed *before* the sweeper runs; the sweeper expires it without stealing the seat a newer hold already took |
| `CrossUserBookingAccessTest` | reading, confirming or cancelling someone else's booking is a 404, and the owner's cancel still releases the seat |

Testcontainers starts a real `postgres:17-alpine` and Flyway migrates it, so the tests exercise the
same `FOR UPDATE` semantics and partial unique index as production. Each test asserts
`current_database() = 'test'` first, so a mis-wired datasource fails loudly instead of quietly
testing the developer's database.

## 8. Docker

```bash
docker build -t seatlock:local .
docker run --rm -p 8080:8080 --network host \
  -e DB_HOST=localhost -e DB_PORT=5433 -e DB_NAME=seatlock -e DB_USER=seatlock -e DB_PASSWORD=seatlock \
  -e JWT_SECRET="$JWT_SECRET" seatlock:local
```

Multi-stage: Maven + JDK 21 build stage, JRE 21 Alpine runtime, non-root user, `MaxRAMPercentage` so
the JVM respects container limits.

### Hosted demo

`render.yaml` is a Render Blueprint: one free Docker web service (`seatlock-api`) plus one free
Render Postgres. Apply it from `https://render.com/deploy?repo=https://github.com/irishprajapati/seatlock`.
Render generates `JWT_SECRET` and `ADMIN_PASSWORD`; read the admin password from the service's
Environment tab. The free plan spins down after 15 idle minutes (about a minute to wake) and the free
database is deleted after 30 days.

`frontend/vercel.json` proxies `/api` and `/actuator` from the deployed Vercel site to that Render URL,
so the browser keeps one origin and the API needs no CORS configuration.

## 9. Layout

```
src/main/java/com/seatlock/
├── auth/       register, login, current user
├── booking/    hold / confirm / cancel / list, sweeper, expiry
├── common/     ApiException, ProblemDetail handler, PageResponse, OpenAPI
├── event/      events, seats, seat map, native FOR UPDATE lock
├── security/   filter chain, JWT encode/decode, entry points
└── user/       entity, roles, admin bootstrap
src/main/resources/db/migration/V1__init.sql
src/test/java/com/seatlock/...   integration tests (Testcontainers)
```

Package by feature: a feature folder holds its controller, service, repositories, entities and DTOs.
DTOs stay in a `dto` subpackage and are the only types the controllers expose — entities never reach
JSON.

## 10. Known limits

- **No payment.** Confirming is a state change, not a transaction with a provider.
- **Seats are generated with IDENTITY ids**, which disables Hibernate JDBC batching: a 100×100 event
  costs 10 000 individual inserts. Fine at normal venue sizes; switch to a sequence with
  `allocationSize` if you ever need more.
- **Availability can lag by up to `HOLD_SWEEP_INTERVAL`** in the seat map: a seat whose hold just
  expired may still read `HELD`. The hold path reclaims it immediately regardless.
- **The sweeper may run on several replicas at once.** That is safe: every hold is expired under its
  booking-row lock after a status re-check, so the second replica finds nothing to do.
- **No per-user hold cap.** A user could hold many different seats at once (each request is capped at
  six). Worth adding if abuse becomes a concern.
