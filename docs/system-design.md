# Px100 — System Design

## 1. Scope

Px100 sells a simulated drop of **100 pairs** of one sneaker, divided across ten UK sizes. Guests select one size and buy one pair per request. There are no accounts, payments, reservations or shipping. A guest can intentionally make separate purchases.

The main requirement is to prevent overselling when requests arrive at the same time.

## 2. Architecture

The backend is one Spring Boot application with controller, service and repository layers. The React frontend is a separate application. PostgreSQL stores both inventory and purchase outcomes.

```mermaid
flowchart LR
    Guest[Guest browser] --> UI[React and TypeScript]
    UI -->|/api/v1| Proxy[Vite proxy locally or Nginx in Docker]
    Proxy --> Controller[Spring MVC controllers]
    Controller --> Service[Transactional services]
    Service --> Repository[Spring JDBC repositories]
    Repository --> DB[(PostgreSQL 17)]
```

| Part | Responsibility |
|---|---|
| `ProductView` and `SizeSelector` | Display stock, selection, progress and outcomes |
| `useInventory` | Fetch and refresh availability; cancel superseded reads |
| `usePurchase` | Manage purchase state, attempt keys and retries |
| `productApi` | Send HTTP requests and map API errors |
| Controllers | Validate HTTP input and return responses |
| Services | Apply business rules and define transaction boundaries |
| Repositories | Run parameterised SQL and map database rows to Java records |

Spring injects dependencies through constructors. Java records hold API and database data. The project uses JDBC rather than JPA entities so the stock and idempotency operations are explicit SQL.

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

In the diagram, `||` means exactly one and `o{` means zero or more. The schema permits a product without inventory rows, although the application requires seeded inventory to return availability.

Size codes are strings so they support values such as `"5.5"`. The repository sorts them numerically.

### Keys, constraints and indexes

- Inventory checks enforce `initial_quantity >= 0` and `0 <= remaining <= initial_quantity`.
- Attempt quantity must equal one. Status must be `IN_PROGRESS`, `SUCCESS` or `SIZE_SOLD_OUT`.
- Outcome constraints require fields appropriate to the status: success has a purchase UUID and HTTP 201; sold-out has no purchase UUID and HTTP 409. Both require a response and completion time.
- `response_body` must be a JSON object when present.
- Primary keys and the unique `purchase_id` constraint provide indexes for their keys. A separate index covers attempt `(product_id, size_code)` references.

### Why store the response?

`idempotency_key` identifies the submitted purchase intent. `purchase_id` identifies a successful purchase. They are different UUIDs.

`http_status` and `response_body` preserve the original HTTP outcome. A retry can return that same result without buying again. The stored response supports idempotency; the conditional stock update prevents overselling.

### Initial stock

| UK size | Pairs |
|---|---:|
| 5 | 5 |
| 5.5 | 5 |
| 6 | 10 |
| 6.5 | 10 |
| 7 | 15 |
| 7.5 | 15 |
| 8 | 15 |
| 8.5 | 10 |
| 9 | 10 |
| 10 | 5 |
| **Total** | **100** |

The migration verifies the initial total. Restarting the API does not reseed an existing drop. Add new migrations for later schema changes instead of editing an already-applied V1 migration.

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

## 6. Inventory Reads and Frontend Recovery

`InventoryService` reads the product and size rows in a read-only `REPEATABLE_READ` transaction. It calculates totals from those rows, rather than storing a separate total counter. Availability is a snapshot and does not reserve a pair.

The UI uses React state and refs, not a reducer or global state library:

- A new Buy Now request gets a UUID from the `uuid` package. A synchronous busy ref and disabled controls block repeat submissions.
- Success clears the pending attempt, shows the reference, clears selection and refreshes stock.
- Sold-out clears the attempt, shows the message and refreshes availability.
- HTTP 400 clears the invalid attempt so the input can be corrected.
- A network or other unresolved error retains the exact key/body. Size changes are blocked and the main button becomes **Retry purchase**.

Selecting a size after success does not itself create another request. A subsequent purchase uses a new key. The previous confirmation is hidden when the next request begins.

Pending attempts and confirmations are held only in memory. A page refresh loses them, so cross-refresh recovery is not implemented. An idempotency key is not a guest identity or a one-pair-per-person control. A persistent key conflict also has no dedicated UI resolution flow.

## 7. Security

Spring Security permits guest GET inventory and POST buy requests, uses stateless sessions, and allows Swagger GET routes only under the `local` profile. Other routes are denied except error dispatches. CSRF is ignored only for the purchase endpoint; there is no login, JWT or authentication cookie.

Validation runs on the backend independently of the UI. JDBC binds SQL parameters. The exception handler returns public messages rather than SQL/database details for known database failures.

The proxy setup keeps browser requests on one origin. Database credentials belong in backend configuration, never in frontend build variables. Although Actuator health is configured, the current security rules deny `/actuator/health`.

## 8. Deployment and Blue-Green Switching

The UI container serves built files using unprivileged Nginx and forwards `/api/` to its API. A separate gateway selects the active UI slot.

```mermaid
flowchart LR
    Browser --> Gateway[Nginx gateway: port 80]
    Gateway --> ActiveUI[Active Blue or Green UI]
    ActiveUI --> ActiveAPI[Matching API slot]
    ActiveAPI --> DB[(Shared PostgreSQL volume)]
```

Blue and Green are versions within the same production environment. Both pairs can run on one EC2 host using separate Docker networks. Each UI resolves `px100-api` to its matching slot. PostgreSQL is shared across the two API versions and is not published by production Compose.

The repository gateway configuration defaults to Blue; the running host can select Green. Switching changes routing, not API version numbering or database contents. Test the candidate version before switching. Any schema migration must remain compatible with both running versions. Do not roll back to a known-broken image.

GitHub Actions CI runs API/UI checks, Sonar analysis and Docker builds. A separate manual workflow publishes tagged images to ECR using AWS OIDC credentials. EC2 deployment and Nginx switching remain manual.

The deployed setup uses HTTP. One host and one shared database remain failure points. Compose checks PostgreSQL readiness but does not provide an API readiness gate. HTTPS, broader monitoring and backup/recovery practice remain follow-up work.

## 9. Verification and Trade-offs

- Six backend integration tests use real PostgreSQL in an isolated schema. They cover inventory, invalid requests, successful purchases, replay, ten requests for one pair, and 350 requests for the full 100-pair drop.
- Concurrency tests call the transactional service. They are not an HTTP load benchmark against AWS.
- Two frontend hook tests cover separate purchase keys and same-key retry after a network failure. There is no full browser end-to-end suite.
- JDBC keeps the critical SQL explicit. JPA with suitable concurrency control could also work.
- A single database transaction avoids adding a distributed lock, Redis or a message broker for this scope.
- Missing direct tests include simultaneous same-key claims, conflicting payloads and injected rollback failures. Frontend coverage and operational verification are also incomplete.

For a much larger traffic spike, a waiting room with controlled admission is a possible addition. It is not implemented, does not reserve stock, and does not establish million-user capacity. PostgreSQL would still enforce inventory integrity.

For application startup, see [setup.md](setup.md). For project goals and features, see the [README](../README.md).

## 10. Database Commands

These local commands are consolidated from the former database guide. Schema, relationships and stock allocation are described above.

### Docker image and container

- Image: `postgres:17`
- Local container: `px100-postgres-dev`
- Database: `px100`
- Database user: `px100_local`
- Local port: `5432`

The image provides PostgreSQL. The container runs it. A Docker volume
stores database files independently of the container.

#### Download the image

```bash
docker pull postgres:17
```

#### Configure credentials

From the `px100/api` directory:

```bash
[ -f .env ] || cp .env.example .env
```

Edit `.env` with your local values:

```dotenv
POSTGRES_DB=px100
POSTGRES_USER=px100_local
POSTGRES_PASSWORD=replace_with_your_password
PX100_DB_URL=jdbc:postgresql://localhost:5432/px100
```

Keep `.env` out of Git. Commit `.env.example` with placeholder values.

#### Create the container

Run this only if `px100-postgres-dev` does not already exist:

```bash
docker run --name px100-postgres-dev \
  --env-file .env \
  -p 127.0.0.1:5432:5432 \
  -v px100-postgres-dev-data:/var/lib/postgresql/data \
  -d postgres:17
```

This creates a named volume, `px100-postgres-dev-data`, for persistent data.

The PostgreSQL initialization variables apply when the volume is first
initialized. Changing `.env` later does not change an existing database
password.

#### Manage the container

List running containers:

```bash
docker ps
```

List all containers, including stopped containers:

```bash
docker ps -a
```

Start or stop PostgreSQL:

```bash
docker start px100-postgres-dev
```

```bash
docker stop px100-postgres-dev
```

### Connect to PostgreSQL

Open the PostgreSQL command-line client inside the container:

```bash
docker exec -it px100-postgres-dev \
  psql -U px100_local -d px100
```

For PostgreSQL installed locally, connect with:

```bash
psql -h localhost -U px100_local -d px100
```

The following commands run inside `psql`.

List databases:

```sql
\l
```

Show the current connection:

```sql
\conninfo
```

List schemas:

```sql
\dn
```

List tables in the application schema:

```sql
\dt public.*
```

Inspect table columns, keys, indexes, and constraints:

```sql
\d public.product
\d public.inventory
\d public.purchase_attempt
```

Exit:

```sql
\q
```

If you changed the database name or user in `.env`, use your configured
values instead of `px100` and `px100_local`.

### Check application data

Run these SQL statements inside `psql`.

#### Product details

```sql
SELECT *
FROM public.product;
```

#### Stock by size

```sql
SELECT
    product_id,
    size_code,
    initial_quantity,
    remaining,
    initial_quantity - remaining AS sold
FROM public.inventory
ORDER BY product_id, size_code::numeric;
```

#### Total stock

```sql
SELECT
    product_id,
    SUM(initial_quantity) AS initial_stock,
    SUM(remaining) AS remaining_stock,
    SUM(initial_quantity - remaining) AS sold
FROM public.inventory
GROUP BY product_id;
```

For the current drop, initial stock should total 100 pairs.

#### Recent purchase attempts

```sql
SELECT
    idempotency_key,
    purchase_id,
    product_id,
    size_code,
    quantity,
    status,
    http_status,
    created_at
FROM public.purchase_attempt
ORDER BY created_at DESC
LIMIT 20;
```

#### Successful purchases

```sql
SELECT COUNT(*) AS successful_purchases
FROM public.purchase_attempt
WHERE product_id = 'px100-sneaker'
  AND status = 'SUCCESS';
```

#### Check for invalid stock

```sql
SELECT *
FROM public.inventory
WHERE remaining < 0
   OR remaining > initial_quantity;
```

This query should return no rows.

#### Run a query directly from the terminal

You do not need to open an interactive session:

```bash
docker exec px100-postgres-dev \
  psql -U px100_local -d px100 \
  -c "SELECT size_code, remaining FROM public.inventory ORDER BY size_code::numeric;"
```
