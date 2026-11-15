# Px100 Database

Px100 uses PostgreSQL 17 running in Docker. Spring Boot connects to
PostgreSQL through JDBC, and Flyway manages schema migrations.

## 1. Docker Image and Container

- Image: `postgres:17`
- Local container: `px100-postgres-dev`
- Database: `px100`
- Database user: `px100_local`
- Local port: `5432`

The image provides PostgreSQL. The container runs it. A Docker volume
stores database files independently of the container.

### Download the image

```bash
docker pull postgres:17
```

### Configure credentials

From the `px100/api` directory:

```bash
cp .env.example .env
```

Edit `.env` with your local values:

```dotenv
POSTGRES_DB=px100
POSTGRES_USER=px100_local
POSTGRES_PASSWORD=replace_with_your_password
PX100_DB_URL=jdbc:postgresql://localhost:5432/px100
```

Keep `.env` out of Git. Commit `.env.example` with placeholder values.

### Create the container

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

### Manage the container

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

View recent logs:

```bash
docker logs --tail 50 px100-postgres-dev
```

Check readiness:

```bash
docker exec px100-postgres-dev pg_isready -U px100_local -d px100
```

## 2. Database Schema

Px100 has three application tables:

| Table | Purpose |
|---|---|
| `product` | Sneaker details and sizing system |
| `inventory` | Initial and remaining stock for each size |
| `purchase_attempt` | Idempotency keys and recorded purchase outcomes |

Flyway also creates `flyway_schema_history` to track migrations.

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

### Relationships

- `inventory.product_id` references `product.id`.
- `inventory` has a composite primary key: `(product_id, size_code)`.
- `purchase_attempt.(product_id, size_code)` references the matching
  inventory entry.
- Each idempotency key identifies one purchase attempt.
- A successful purchase receives a unique purchase ID.

### Integrity constraints

- Initial stock cannot be negative.
- Remaining stock must be between zero and initial stock.
- Purchase quantity must equal one.
- Purchase status must be `IN_PROGRESS`, `SUCCESS`, or `SIZE_SOLD_OUT`.
- Recorded response fields must match the purchase status.

`size_code` is text, allowing values such as `"5"` and `"5.5"`.
The repository sorts these values numerically.

## 3. Stock Distribution

The original V1 migration contains:

| UK size | Initial pairs |
|---|---:|
| 6 | 10 |
| 7 | 20 |
| 8 | 30 |
| 9 | 25 |
| 10 | 15 |
| **Total** | **100** |

The planned expanded distribution is:

| UK size | Initial pairs |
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

The expanded distribution takes effect only after its migration is added
and successfully applied. Query the database to confirm the current data.

## 4. Connect to PostgreSQL

Open the PostgreSQL command-line client inside the container:

```bash
docker exec -it px100-postgres-dev \
  psql -U px100_local -d px100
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

## 5. Check Application Data

Run these SQL statements inside `psql`.

### Product details

```sql
SELECT *
FROM public.product;
```

### Stock by size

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

### Total stock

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

### Recent purchase attempts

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

### Successful purchases

```sql
SELECT COUNT(*) AS successful_purchases
FROM public.purchase_attempt
WHERE product_id = 'px100-sneaker'
  AND status = 'SUCCESS';
```

### Check for invalid stock

```sql
SELECT *
FROM public.inventory
WHERE remaining < 0
   OR remaining > initial_quantity;
```

This query should return no rows.

### Run a query directly from the terminal

You do not need to open an interactive session:

```bash
docker exec px100-postgres-dev \
  psql -U px100_local -d px100 \
  -c "SELECT size_code, remaining FROM public.inventory ORDER BY size_code::numeric;"
```

## 6. Flyway Migrations

Migration files are stored in:

```text
px100/api/src/main/resources/db/
```

The backend configures Flyway to read `classpath:db`.

Existing initial migration:

```text
V1__db_init.sql
```

Planned migration for the expanded size distribution:

```text
V2__sizes.sql
```

Migration filenames use an uppercase `V` and two underscores.

Start the backend from `px100/api`:

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

Flyway applies pending migrations during startup.

Inspect migration history:

```sql
SELECT
    installed_rank,
    version,
    description,
    script,
    installed_on,
    success
FROM public.flyway_schema_history
ORDER BY installed_rank;
```

Do not edit an already applied migration. Add a new version for subsequent
schema or seed-data changes.

Do not run Flyway migration files manually through `psql`, because that
would bypass Flyway's migration tracking.

## 7. Preventing Overselling

The backend decrements stock with a conditional update:

```sql
UPDATE inventory
SET remaining = remaining - 1
WHERE product_id = :productId
  AND size_code = :sizeCode
  AND remaining > 0
RETURNING remaining;
```

PostgreSQL coordinates concurrent updates to the same inventory row.
When only one pair remains, only one competing request can decrement it.

The stock update and recorded purchase outcome run in the same transaction.
If either operation fails, the transaction rolls back.

The idempotency key lets the backend return the recorded outcome when a
client retries the same purchase.

## 8. Troubleshooting

### Container does not appear in `docker ps`

Check stopped containers:

```bash
docker ps -a
```

Then start it:

```bash
docker start px100-postgres-dev
```

### Cannot connect to the Docker daemon

Start Docker Desktop and check:

```bash
docker info
```

### No application tables appear

Confirm the connection and tables:

```sql
\conninfo
\dt public.*
```

Then check:

- The backend uses the `local` profile.
- Its JDBC URL points to this database.
- Migration files are in the configured directory.
- Backend startup logs show successful Flyway migration.

If only `flyway_schema_history` exists, inspect its rows to see whether
the application migrations have actually run.