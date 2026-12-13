# Setup

## Requirements

Install **Git**, **JDK 17**, and **Node.js 24 with npm**. For the database, choose **Docker** or **PostgreSQL 17 installed locally**. Maven is included through the Maven Wrapper.

Check that Java 17 and Node.js 24 are active:

```bash
java -version
node --version
npm --version
```

Commands below use Bash/zsh. On Windows, use Git Bash and replace `./mvnw` with `./mvnw.cmd`.

## 1. Clone the project

```bash
git clone https://github.com/Thazinhlaing/Px100.git
cd Px100
```

## 2. Configure the API

```bash
cd px100/api
[ -f .env ] || cp .env.example .env
```

Set `POSTGRES_PASSWORD` in `.env`. For a new Docker database, choose a password; Docker creates the user with it. For an existing database, use its user's current password. Keep the other example values unchanged and unquoted. Do not commit `.env`.

## 3. Set up PostgreSQL

Choose **one** option.

### Option A: Docker

Start Docker first.

From `px100/api`, run once to create the container:

```bash
docker run --name px100-postgres-dev \
  --env-file .env \
  -p 127.0.0.1:5432:5432 \
  -v px100-postgres-dev-data:/var/lib/postgresql/data \
  -d postgres:17
```

If the container already exists, use this instead:

```bash
docker start px100-postgres-dev
```

Wait until this reports `accepting connections`:

```bash
docker exec px100-postgres-dev pg_isready -U px100_local -d px100
```

The volume keeps database data between restarts. Changing `.env` does not change an existing database password.

### Option B: Local PostgreSQL — no Docker

Install PostgreSQL 17 and start its service. Connect using your PostgreSQL administrator account, for example:

```bash
psql -U postgres -d postgres
```

Run the following in `psql`. When prompted, enter the same password you set in the API `.env`:

```sql
CREATE USER px100_local;
\password px100_local
CREATE DATABASE px100 OWNER px100_local;
\q
```

Skip creating the user/database if they already exist. The example API `.env` connects to `localhost:5432/px100`; update it if your local PostgreSQL uses another port or database. Flyway creates the application tables when the API starts.

## 4. Start the API

In the same `px100/api` terminal:

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

On a fresh database, Flyway creates the tables and seeds 100 pairs.

- Inventory: http://localhost:8081/api/v1/inventory
- Swagger: http://localhost:8081/swagger-ui.html

## 5. Start the UI

Open a second terminal at the repository root:

```bash
cd px100/ui
[ -f .env ] || cp .env.example .env
```

Check the UI `.env` values:

```dotenv
VITE_API_BASE_URL=/api/v1
API_PROXY_TARGET=http://localhost:8081
```

If you use nvm, select Node.js 24 in this terminal first:

```bash
nvm use 24
```

If that version is not installed, run `nvm install 24` once. You can skip these nvm commands if Node.js 24 is already active.

Install dependencies and start the UI:

```bash
npm ci
npm run dev
```

Open **http://localhost:5173**, or the URL Vite prints. Select a size and click **Buy Now** to make a simulated purchase. Each successful purchase consumes one local pair; restarting does not reset stock.

## Run checks

From `px100/api`, with PostgreSQL running:

```bash
./mvnw verify
```

Backend tests use an isolated schema and leave the local drop unchanged.

From `px100/ui`:

```bash
npm run lint
npm test
npm run build
```

## Troubleshooting

- **Connection refused:** check that PostgreSQL is running.
- **Password authentication failed:** match `.env` to the database user's actual password. Editing `.env` does not change an existing database password.
- **Port 5432 already in use:** check for another PostgreSQL service or container. Use one database option at a time.
- **`styleText` error:** check `node --version` in the UI terminal and switch to Node.js 24.

### Flyway checksum mismatch

This can happen when an existing database applied an older version of `V1__db_init.sql`. A fresh database does not have this mismatch.

For a local Docker database, stop the API and run the following **only if you can discard the test data**. It deletes all local Px100 tables and purchases.

```bash
docker exec px100-postgres-dev psql -U px100_local -d px100 \
  -c "DROP SCHEMA public CASCADE; CREATE SCHEMA public;"
```

Restart the API to recreate the tables and initial 100 pairs. Keep applied migrations unchanged; use a new migration for later schema changes.

## Stop

Press **Ctrl+C** in the API and UI terminals. If you used Docker, also run:

```bash
docker stop px100-postgres-dev
```
