# Px100 — System design

Status: Draft for review. This is an implementation proposal, not a description of deployed software.

## 1. Scope and decisions

Confirmed product scope: one sneaker in one fixed colorway, 100 pairs divided by size, guest access, and simulated purchases. The actual colorway remains to be selected; color is product information rather than a selectable inventory variant. No payment, shipping, accounts, restocking, or size substitution.

Proposed technical baseline: React/TypeScript, Spring Boot, PostgreSQL, Maven Wrapper, versioned migrations, and GitHub Actions. Vite is proposed instead of the original brief's Create React App; confirm whether CRA is mandatory before scaffolding. Runtime versions, size system/allocation, and hosting remain open.

## 2. Architecture

Use a modular monolith: one backend deployment with modules for inventory and purchasing, supported by one relational database. The frontend is a separate static build. Multiple instances of the same API can share the database without changing purchase correctness.

```mermaid
flowchart LR
    Guest[Guest browser] --> UI[React product page]
    UI -->|HTTPS /api| Edge[Public routing and rate limits]
    Edge --> Controller[Spring Boot controllers]
    Controller --> Service[Inventory and purchase services]
    Service --> Repository[Repositories using parameterized SQL]
    Repository --> DB[(PostgreSQL primary)]
    Service --> Ops[Logs and metrics]
```

Prefer one public origin. Route browser `/api/inventory` and `/api/buy` to backend `/inventory` and `/buy`. Use an equivalent development proxy locally. Read inventory from the primary; no cache or read replica is required initially.

Guest access means these product endpoints require no login. It does not expose database access or administrative controls. No user table, JWT, authentication server, or server-side guest session is needed for this scope.

## 3. Design patterns and responsibilities

| Pattern | Application | Reason |
|---|---|---|
| Controller–Service–Repository | Controllers handle HTTP; services coordinate rules; repositories access PostgreSQL | Keeps transport, business decisions, and persistence separate |
| DTOs | Typed requests/responses independent of database rows | Makes the API explicit and limits exposed fields |
| Idempotent Receiver | Durable attempt key and recorded outcome | Repeated delivery of one intent cannot consume another pair |
| State machine | React typed reducer and a separate inventory-fetch state | Makes pending, confirmed, and recovery transitions predictable |
| Dependency injection | Spring-managed services and repositories | Supports focused testing and transaction management |

Choose Spring JDBC for the explicit conditional update and idempotency SQL. JPA is possible but unnecessary for this small model. Repositories use the same transaction-bound connection. Do not create a separate connection or independent transaction for recording the outcome.

Suggested organization:

```text
client/src/
  features/product/       # Product view, size selection, purchase reducer
  api/                    # Typed HTTP client
server/src/main/java/<basepackage>/
  inventory/              # Controller, service, repository, DTOs
  purchase/               # Controller, transactional service, repository, DTOs
  common/                 # Error mapping and configuration
server/src/main/resources/db/migration/
docs/
```

These are proposed paths; no application files are created by this document.

## 4. Data model

```mermaid
erDiagram
    PRODUCT ||--|{ SIZE_INVENTORY : has
    SIZE_INVENTORY ||--o{ PURCHASE_ATTEMPT : receives
    PRODUCT {
        text id PK
        text name
        text description
        text colorway
        text image_url
        text size_system
    }
    SIZE_INVENTORY {
        text product_id PK,FK
        text size_code PK
        integer initial_quantity
        integer remaining
    }
    PURCHASE_ATTEMPT {
        uuid idempotency_key PK
        text product_id FK
        text size_code FK
        integer quantity
        text status
        uuid purchase_id UK
        integer http_status
        jsonb response_body
        timestamptz created_at
        timestamptz completed_at
    }
```

- Inventory has composite primary key `(product_id, size_code)`.
- Attempts have a composite foreign key to the selected inventory row.
- Each size requires `initial_quantity >= 0` and `0 <= remaining <= initial_quantity`.
- Each attempt requires quantity = 1 and an allowed status. A successful outcome requires a unique, non-null purchase UUID; sold-out outcomes have no purchase UUID.
- A successful attempt is the purchase record; a separate purchase table is unnecessary in this slice.
- The initial migration seeds size quantities summing to exactly 100. A row-level CHECK cannot enforce that cross-row sum: verify it in the migration and integration tests. Initial quantities are immutable through the public API.
- Total remaining inventory is calculated from the size rows, never decremented separately.
- Query product and all size rows in one statement, then calculate the response total from those returned rows. This keeps totals and size values from different snapshots from being mixed.
- Retain idempotency outcomes for the lifetime of the drop. Deleting keys early can allow late retries to consume stock again. Any future retention limit must change the recovery contract explicitly.

## 5. Concurrency and purchase transaction

Use Read Committed isolation and a conditional database update scoped to the selected size. Database row locks induced by the update coordinate all API instances. The algorithm is not lock-free, and in-memory synchronized blocks are not its correctness mechanism.

### Transaction algorithm

1. Validate JSON, key format, fixed product, supported size, and quantity. Canonicalize to a stable product/size/quantity tuple.
2. Begin a Spring-managed transaction and claim the key with `INSERT ... ON CONFLICT DO NOTHING RETURNING idempotency_key`. The inserted row is temporarily IN_PROGRESS inside this transaction only.
3. If the insert did not claim the key, read its committed outcome in a separate SQL statement. Compare its payload tuple. Return the stored terminal outcome for a match, or key-conflict for a mismatch. Never decrement in this branch.
4. For a newly claimed key, execute:

```sql
UPDATE size_inventory
SET remaining = remaining - 1
WHERE product_id = :productId
  AND size_code = :sizeCode
  AND remaining > 0
RETURNING remaining;
```

5. One returned row means success: generate the purchase UUID and persist the terminal response. Zero rows for a validated existing size means SIZE_SOLD_OUT: persist that terminal outcome without a stock change.
6. Commit the stock change and terminal attempt outcome together. Only then may the controller send the result.

Do not commit IN_PROGRESS rows. Every normal owner branch must finalize the outcome; unexpected exceptions must roll back the transaction. Add tests that no committed IN_PROGRESS row remains after any path. Configure rollback rules explicitly for checked exceptions as well as unchecked exceptions. Use a public transactional service method invoked through the Spring proxy, not self-invocation.

Concurrent inserts of the same key wait on the uniqueness check within bounded timeouts. If the owner commits, a later statement at Read Committed can read its outcome. If it rolls back, the competing insert can become owner. Avoid catching a uniqueness exception and continuing in an aborted transaction; use ON CONFLICT. If a committed outcome cannot be found unexpectedly, fail retryably without changing stock.

### Why the last pair cannot oversell

For two distinct attempts buying the final pair of the same size, one update takes the row lock. After it commits, the other update reevaluates `remaining > 0` against zero and returns no row. If the first transaction rolls back, its pair remains available. Different sizes can update independent rows.

The database enforces nonnegative stock, while the transaction couples every decrement to a durable success. Validate on real PostgreSQL, including two API processes sharing the same database.

### Lost response

The transaction may commit before the response is lost. The browser retries the same key and payload; the backend returns the original recorded outcome. Replay that outcome before checking current stock, so an old success remains a success after the drop sells out.

## 6. API contracts

All bodies are JSON. Use `Cache-Control: no-store` for inventory and purchase responses. Return a request correlation ID; never expose stack traces. The following values and size labels are illustrative until seed allocation is agreed.

### GET /inventory

200 response:

```json
{
  "productId": "px100-sneaker",
  "name": "Px100 Limited Edition",
  "description": "Limited-edition sneaker demo drop",
  "colorway": "<confirmed colorway>",
  "imageUrl": "/images/sneaker.webp",
  "sizeSystem": "UK",
  "initialQuantity": 100,
  "remaining": 100,
  "sizes": [
    { "size": "6", "remaining": 10 },
    { "size": "7", "remaining": 20 },
    { "size": "8", "remaining": 30 },
    { "size": "9", "remaining": 25 },
    { "size": "10", "remaining": 15 }
  ]
}
```

Return 503 / SERVICE_UNAVAILABLE if inventory cannot be read. Database failure is not zero inventory.

### POST /buy

Header: `Idempotency-Key: <cryptographically random UUID>`.

```json
{ "productId": "px100-sneaker", "size": "8", "quantity": 1 }
```

201 for a committed success, including same-key replay:

```json
{
  "status": "SUCCESS",
  "purchaseId": "<UUID>",
  "productId": "px100-sneaker",
  "size": "8",
  "quantity": 1,
  "sizeRemainingAfterPurchase": 29
}
```

The remaining value is historical. Fetch inventory separately for current availability; do not imply the replay is a new purchase.

409 for a recorded selected-size rejection:

```json
{
  "code": "SIZE_SOLD_OUT",
  "message": "The selected size is sold out.",
  "productId": "px100-sneaker",
  "size": "8"
}
```

The same result covers requests after the entire drop sells out. Refresh inventory to distinguish that presentation; do not claim the whole drop is sold out from a single unavailable size.

| HTTP / code | Meaning | Recovery |
|---|---|---|
| 400 / INVALID_REQUEST | Invalid key, body, product, size, or quantity | Correct input; do not silently replace an unresolved attempt |
| 409 / SIZE_SOLD_OUT | Terminal recorded size rejection | Refresh sizes; explicit new intent for another size |
| 409 / IDEMPOTENCY_KEY_CONFLICT | Existing key bound to a different payload | Do not create a replacement key automatically; preserve original recovery data |
| 429 / RATE_LIMITED | Admission rejected | Honor Retry-After, retry same key and payload |
| 503 / SERVICE_UNAVAILABLE | Database outage, lock timeout, or unresolved transient failure | Retry same key and payload |
| 500 / INTERNAL_ERROR | Unexpected failure | Treat purchase as uncertain; retry same key and payload |

Use `{ "code": "...", "message": "..." }` for other errors. Send current correlation ID in `X-Request-Id` rather than storing it inside replayed bodies. Store and replay only the terminal purchase status/body; 400, key-conflict, 429, 500, and 503 are not new recorded purchase outcomes.

If key-conflict occurs, it does not reveal whether the original different payload succeeded. Do not clear unresolved recovery data as if this were a sold-out response. There is no separate public lookup or reset endpoint.

## 7. Frontend state and recovery

Use a typed reducer for purchase state: idle → pending → success / size-sold-out / uncertain. Treat rate limiting as retryable uncertainty with a delay. Track inventory fetch state separately so an availability refresh cannot erase purchase confirmation.

Before POST, persist the key and exact payload in session storage; block submission if this fails. Keep a synchronous submission guard in addition to the rendered disabled button. While unresolved, prevent size changes and new attempts. On reload restore and reconcile the original payload before enabling new purchases. Preserve the last confirmed size/reference for same-session display. Storage loss means recovery is not guaranteed; there is no account history.

The key identifies an attempt, not a person. No authentication token or guest ID is needed. Guest access permits intentional multiple purchases and cannot guarantee one pair per person.

## 8. Timeouts, overload, and security

Proposed initial timeout budget, to validate in staging: database lock timeout 2 seconds, transaction/statement budget 5 seconds, edge timeout 15 seconds, browser wait timeout 20 seconds. These limits must be configured together; verify the database/driver cancellation behavior. The frontend slow-response explanation starts at 10 seconds and does not change the outcome. Pool acquisition and server request execution also require bounded waits.

Keep transactions short, make no external calls inside them, and return retryable errors when capacity is exhausted. Do not retry whole transactions under a fresh key. Bound the aggregate database pool across API instances to the database capacity. Numerical pool sizes and rate limits await load measurements and provider limits.

Use HTTPS, parameterized SQL, strict validation, limited request body sizes, restricted production origins when needed, least-privilege runtime database access, separate migration credentials, and minimal health responses. Keep the database off the public network where hosting supports it. Do not log keys, secrets, or full recovery payloads. Exclude POST purchases from caching, automatic background replay, or prefetching. No cookie-based account authentication is used; revisit CSRF protection if cookies or authenticated sessions are introduced.

Rate limits help control abuse but are neither identity checks nor a replacement for transaction correctness. A purchase reference alone is not a fulfillment credential.

## 9. Scalability: one specific architectural change

For a theoretical million-user spike, add an edge waiting room with controlled admission before the purchase API. Admit traffic at measured backend capacity and validate admission tokens server-side to prevent direct API bypass. The waiting page can be served without opening a database connection for each waiting user.

This changes admission capacity, not inventory ownership: PostgreSQL remains authoritative. Admission does not guarantee stock or FIFO fairness. Token expiry, queue position, accessibility, anti-bypass, and overload behavior require a separate design before that feature is built. Do not claim million-user capacity without testing.

## 10. Operations and correctness evidence

Use versioned migrations to initialize stock once. Never reset stock during startup or deployment. Maintain correlation logs, outcome counters, latency measurements, lock/pool metrics, and invariant checks per size and overall. Keep production write smoke tests away from the real drop.

Required verification includes last-pair contention, same-key contention, payload mismatch, rollback after decrement, lost response after commit, restart persistence, two API instances, and consistent inventory response totals. See testing.md for the broader plan; its older shared-stock cases must be aligned during the next review.

## 11. Tradeoffs and open decisions

- PostgreSQL provides durable stock and outcomes in one transaction; Redis and distributed locks add unnecessary coordination for this slice.
- Conditional updates make the stock predicate explicit; an optimistic version/retry loop or SELECT FOR UPDATE would also be possible but is not required here.
- The combined attempt/purchase record keeps the model small; real checkout would require a different lifecycle for reservations and payments.
- A typed React reducer is sufficient for one page; no global state library is needed initially.
- Confirm database/tooling proposals, supported sizes/allocation, runtime versions, hosting/region/budget, and measured capacity before implementation or provisioning as appropriate.

## 12. References

- [PostgreSQL transaction isolation](https://www.postgresql.org/docs/current/transaction-iso.html) — Read Committed update and conflict behavior.
- [Spring transactional annotations](https://docs.spring.io/spring-framework/reference/data-access/transaction/declarative/annotations.html) — transaction boundaries, proxy calls, and rollback configuration.
- [React: Sunsetting Create React App](https://react.dev/blog/2025/02/14/sunsetting-create-react-app) — proposed frontend tooling change.

Related: [Requirements](requirements.md), [User personas](user-personas.md), [User experience](user-experience.md), [Testing](testing.md), [Setup](setup.md), [Deployment](deployment.md).
