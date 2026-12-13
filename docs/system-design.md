# Px100 — System Design

## 1. Scope

Px100 sells a simulated drop of **100 pairs** of one sneaker, divided across ten UK sizes. Guests select one size and buy one pair per request. There are no accounts, payments, reservations or shipping. A guest can intentionally make separate purchases.

The main requirement is to prevent overselling when requests arrive at the same time.

## 2. Architecture

The backend is one Spring Boot application with controller, service and repository layers. The React frontend is a separate application. PostgreSQL stores both inventory and purchase outcomes.

```mermaid
flowchart LR
    Guest[Guest browser] --> UI[React and TypeScript]
    UI -->|/api/v1| Controller[Spring MVC controllers]
    Controller --> Service[Transactional services]
    Service --> Repository[Spring JDBC repositories]
    Repository --> DB[(PostgreSQL 17)]
```

## 3. Database Schema

Flyway creates three application tables from `px100/api/src/main/resources/db/V1__db_init.sql`. It also maintains `flyway_schema_history` to record applied migrations.

```mermaid
erDiagram
    PRODUCT ||--o{ INVENTORY : has
    INVENTORY ||--o{ PURCHASE_ATTEMPT : records

    PRODUCT {
        varchar id PK
        varchar name
        text description
        varchar colorway
        text image_url
        varchar size_system
    }

    INVENTORY {
        varchar product_id PK,FK
        varchar size_code PK
        integer initial_quantity
        integer remaining
    }

    PURCHASE_ATTEMPT {
        uuid idempotency_key PK
        varchar product_id FK
        varchar size_code FK
        integer quantity
        varchar status
        uuid purchase_id UK
        integer http_status
        jsonb response_body
        timestamptz created_at
        timestamptz completed_at
    }
```

### Tables and relationships

- **`product`:** sneaker details, including the fixed Phantom Pink colorway and `/images/px100-sneaker.webp` image path. The UI serves the image file; PostgreSQL stores only the path.
- **`inventory`:** one row per product and size, identified by the composite primary key `(product_id, size_code)`. Each row belongs to one product.
- **`purchase_attempt`:** an attempt references one inventory row through `(product_id, size_code)`. Many attempts can reference the same size, including sold-out attempts. A successful attempt is the purchase record; there is no separate purchase table.

### Keys, constraints and indexes

- Inventory checks enforce `initial_quantity >= 0` and `0 <= remaining <= initial_quantity`.
- Attempt quantity must equal one. Status must be `IN_PROGRESS`, `SUCCESS` or `SIZE_SOLD_OUT`.
- Outcome constraints require fields appropriate to the status: success has a purchase UUID and HTTP 201; sold-out has no purchase UUID and HTTP 409. Both require a response and completion time.
- `response_body` must be a JSON object when present.
- Primary keys and the unique `purchase_id` constraint provide indexes for their keys. A separate index covers attempt `(product_id, size_code)` references.

### Why store the response?

`idempotency_key` identifies the submitted purchase intent. `purchase_id` identifies a successful purchase. They are different UUIDs.

`http_status` and `response_body` preserve the original HTTP outcome. A retry can return that same result without buying again. The stored response supports idempotency; the conditional stock update prevents overselling.



## 4. API Contract

The prefix is configured by `api.base-path=/api/v1`.

| Method | Endpoint | Result |
|---|---|---|
| GET | `/api/v1/inventory` | Product information, calculated totals and size-level availability |
| POST | `/api/v1/buy` | Confirm or reject a purchase, or replay a recorded outcome |

A purchase requires an `Idempotency-Key` UUID header and this JSON body:

```json
{"productId":"px100-sneaker","size":"7","quantity":1}
```

Success returns `purchaseId`, `productId`, `size`, `quantity` and `sizeRemainingAfterPurchase`. The remaining value describes stock immediately after that recorded purchase; it is not live stock when replayed later.

| Status | Meaning |
|---|---|
| 200 | Inventory returned |
| 201 | Purchase confirmed, including replay of a previous success |
| 400 | Invalid body/key, product, size or quantity |
| 409 | `SIZE_SOLD_OUT` or `IDEMPOTENCY_KEY_CONFLICT` |
| 503 | Known inventory, database, transaction or unavailable-outcome failure |

Application errors contain `code` and `message`. Responses use `Cache-Control: no-store`. A database failure is not reported as zero inventory. There is no application rate-limit response, correlation-ID mechanism or purchase-lookup endpoint in the current code.

## 5. Purchase Transaction and Concurrency

`PurchaseService.buy()` uses a Spring transaction with `READ_COMMITTED` isolation, a ten-second timeout and rollback for exceptions.

1. Validate the request and check for an existing key. A matching completed attempt is replayed; a different payload is rejected.
2. For a new key, check that the product and size exist.
3. Claim the unique key using `INSERT ... ON CONFLICT DO NOTHING RETURNING idempotency_key`. If another request already claimed it, read and replay that result after checking the payload.
4. Reduce stock only if it is available:

```sql
UPDATE inventory
SET remaining = remaining - 1
WHERE product_id = :productId
  AND size_code = :sizeCode
  AND remaining > 0
RETURNING remaining;
```

5. A returned row means success. Generate a purchase UUID and store the 201 response. No returned row for a validated size means sold out; store the 409 response.
6. Commit the key claim, stock change and terminal outcome together. The controller responds after the transactional service call commits.

An attempt is `IN_PROGRESS` only inside its transaction during normal processing. An exception before commit rolls back its claim and any decrement. The service will not return an incomplete attempt as a confirmation.

### Different keys competing for the last pair

The UPDATE takes a database row lock. After one transaction consumes the last pair, the next competing update rechecks `remaining > 0` and cannot decrement zero. If the first transaction rolls back, the pair remains available. Different sizes use different stock rows.

### Requests using the same key

Two requests can both initially read “key not found.” The database's unique insert, not that initial read, decides ownership. A competing insert can wait for the other transaction: after a commit it replays the result; after a rollback it can claim the key. Matching retries never perform another stock update.

No Java `synchronized` lock is required. The database coordinates the shared state even if multiple API instances are used. This does not guarantee unlimited capacity: contention, timeouts or database failures can still make requests unavailable.

The stock invariant, without restocking or external data edits, is:

```text
remaining stock + distinct successful purchases = initial stock
```

## 6. Frontend Purchase Flow

The browser loads inventory through `useInventory` and submits purchases through `usePurchase`.

- Each new purchase gets a UUID idempotency key. A synchronous guard blocks duplicate submissions.
- An uncertain outcome keeps the original key and payload for retry and blocks new purchases.
- Success or a sold-out result refreshes inventory. Success also clears the selected size.

Pending attempts and confirmations exist only in memory. Refreshing loses them; buying again after an uncertain result can create a separate purchase.

## 7. Deployment Design

The deployment configuration targets one EC2 instance running Docker Compose:

- An Nginx gateway routes traffic to the active blue or green UI.
- Each UI serves React files and proxies API requests to its matching backend.
- Both API versions share one PostgreSQL container with a persistent Docker volume.

The manual GitHub Actions release workflow publishes API and UI images to ECR. Deploying them to EC2 and switching Nginx traffic are manual steps. Switching application versions does not undo database changes or purchases.

Configuration: [Docker Compose](../.github/compose.production.yml), [gateway](../.github/nginx.production.conf) and [release workflow](../.github/workflows/release.yml).

## 8. Security

Spring Security permits guest `GET /api/v1/inventory` and `POST /api/v1/buy` requests. It does not store authentication in HTTP sessions, and the buy endpoint is excluded from CSRF checks.

Swagger is enabled only under the `local` profile. Other routes are denied apart from error dispatches. Authentication, HTTPS and rate limiting remain future improvements.

## 9. Technology Decisions

| Choice | Reason |
|---|---|
| PostgreSQL | Transactions, row locking and constraints protect shared stock and purchase records. |
| Spring JDBC (`JdbcClient`) | Direct SQL keeps the conditional stock update and key claim explicit. |
| Flyway | Versioned migrations create the schema and track changes. New schema changes use new migrations. |

## 10. Scalability

A proposed improvement for a large traffic spike is a waiting room with controlled admission, limiting how many buyers reach the purchase API at once. PostgreSQL would continue to enforce stock integrity.

This is not implemented, and million-user capacity has not been demonstrated. The single EC2 host is also a single point of failure.

## 11. Verification

| Implemented test | Expected result |
|---|---|
| Ten attempts competing for the last pair | One success and nine sold-out responses. |
| 350 attempts across all sizes, using 16 workers | 100 successes, 250 sold-out responses and no negative stock. |
| Same key and payload submitted again | Original purchase returned without another decrement. |
| Frontend purchase hook | New purchases get new keys; uncertain retries reuse the original key and payload. |

Backend tests use an isolated PostgreSQL schema. The concurrency tests call the service directly; they do not measure deployed HTTP capacity.
