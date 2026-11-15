# Px100 — Local setup

Status: Draft for review. The project has empty client/server folders, but the application, dependency manifests, Compose configuration, wrappers, and scripts have not been scaffolded. Commands marked planned below are not runnable yet.

## 1. Purpose

Define a reproducible local environment for the React frontend, Spring Boot API, and PostgreSQL database. This step writes documentation only; it does not install dependencies, start services, or initialize stock.

## 2. Local readiness check

Observed on the developer machine during setup review:

| Tool | Observed version | Readiness |
|---|---|---|
| Java | 17.0.12 | Installed; differs from the proposed JDK 21 baseline |
| Node.js | 18.20.8 | Installed; upgrade needed for the proposed current Vite tooling |
| npm | 10.8.2 | Installed; align with the selected Node version |
| Docker CLI | 20.10.12 | Installed; engine readiness not verified |
| Docker Compose | 2.2.3 | Installed; compatibility must be verified |
| Git | 2.32.1 | Installed |

A Docker server-info check failed with a CLI panic. This does not establish whether the engine is running; inspect the Docker installation before database setup. No dependencies were installed or upgraded in this review.

The actual application folders are currently nested under `Px100/px100/client` and `Px100/px100/server`, rather than the proposed root-level layout. Both were empty at inspection. Choose whether to keep this layout or flatten it before scaffolding. Root-level commands below describe the proposed layout only.

## 3. Proposed development environment

| Component | Proposed baseline | Version policy |
|---|---|---|
| Java | JDK 21 | Confirm against the selected Spring Boot release; pin toolchain/container version |
| Backend | Stable Spring Boot release, Maven Wrapper | Pin exact compatible release and wrapper version during scaffolding |
| Node.js | Supported Node LTS compatible with selected Vite/tooling | Record exact version in a runtime declaration and CI |
| Frontend | React, TypeScript, proposed Vite tooling | Commit package.json and package-lock.json; CRA requirement remains open |
| Database | Supported PostgreSQL release | Pin container version and use the same major version in tests and deployment |
| Containers | Docker with Compose v2 | Required for local database and PostgreSQL integration tests |
| Source control | Git | Repository ownership/remote verified separately |

These are recommendations rather than installed or verified versions. Vite and Spring Boot publish their current compatibility requirements in the references below. Select compatible versions together before generating projects; do not use floating latest tags in committed configuration.

Optional: IntelliJ IDEA for Java and any TypeScript-capable editor. A globally installed Maven or PostgreSQL server is unnecessary if the wrapper and Docker workflow are used.

### Read-only prerequisite checks

These commands can be used before scaffolding, once the corresponding tools are installed:

```bash
java -version
node --version
npm --version
docker --version
docker compose version
docker info
git --version
```

`docker info` also verifies that the container engine is running. Installation instructions depend on the operating system and will be added if needed.

## 3. Repository layout

Run commands from the actual Px100 repository, not the separate documentation workspace used during planning. On the current machine the project folder is `/Users/thazinhlaing/Documents/airbus/Px100`.

```text
Px100/
├── README.md
├── docs/
├── client/                    # React frontend
├── server/                    # Spring Boot backend
├── .env.example               # Planned: sanitized Compose configuration
├── .env                       # Planned: ignored local configuration
├── compose.yaml               # Planned: local PostgreSQL service named db
└── .github/workflows/         # Planned: CI/CD
```

The intended server includes a committed Maven Wrapper and versioned SQL migrations. The client includes a committed npm lockfile and dev-server proxy configuration. Empty folders alone do not provide runnable applications.

## 4. Local service addresses

| Service | Planned address | Notes |
|---|---|---|
| Frontend | http://localhost:5173 | Browser entry point; bind locally during development |
| API | http://localhost:8080 | Backend endpoint paths have no /api prefix |
| PostgreSQL | localhost:5432 | Bind published database port to loopback; container-internal port 5432 |

The frontend requests `/api/inventory` and `/api/buy`. The proposed Vite development proxy forwards them to the backend and strips `/api`. Use relative browser URLs so production can preserve the same-origin contract. Cross-origin CORS settings are unnecessary for this proxy arrangement.

If a port is changed, update its dependent datasource or proxy configuration too. HTTPS is required for production; local loopback development may use HTTP.

## 5. Configuration contract — planned

### Database container

The root `.env.example` will document these Compose inputs without real credentials:

| Variable | Local role |
|---|---|
| POSTGRES_DB | Database name, proposed px100 |
| POSTGRES_USER | Local database user, proposed px100_local |
| POSTGRES_PASSWORD | Developer-supplied local password |

Compose will read the root `.env` for variable interpolation and explicitly pass the needed values to the database service. Merely placing a file beside the project does not export variables into the backend shell.

### Backend process

Set these variables in the backend terminal or an unshared IDE run configuration:

```text
SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/px100
SPRING_DATASOURCE_USERNAME=px100_local
SPRING_DATASOURCE_PASSWORD=<same local password as the database container>
```

Spring Boot will consume these environment variables. A root `.env` file is not automatically loaded by a separately launched Java process. Do not commit IDE run configurations containing passwords. Production uses secret management and separate controlled migration credentials.

### Frontend

Use the relative `/api` path and a server-side development proxy. No database secret belongs in frontend configuration; client build variables are public. Do not introduce a frontend secret for guest access.

Commit `.env.example` when its configuration exists; ignore real `.env` files and other local secret files. Keep the example contract aligned with compose.yaml and application configuration.

## 6. Startup sequence — planned, not yet verified

### Step 1: Prepare local configuration

After scaffolding creates the example file, copy `.env.example` to `.env` and fill in the local database password. Set the backend environment separately as described above. Until the example and Compose file exist, this step cannot be completed.

### Step 2: Start PostgreSQL

From the repository root:

```bash
docker compose up -d db
docker compose ps
docker compose logs db
```

The planned service has a named persistent volume and database health check. Wait for readiness before starting the API. Container start alone is not proof of database readiness.

### Step 3: Start the backend

In another terminal, from the repository root, with datasource variables set:

```bash
cd server
./mvnw spring-boot:run
```

On Windows use `mvnw.cmd` in the corresponding shell. The wrapper downloads its pinned Maven distribution on first use. Maven dependencies also require network access initially.

A versioned migration creates the product, fixed colorway, and size-level stock only on a fresh database. Initial quantities total 100. Final seed values must be approved before implementation. Migration failure must prevent readiness; restarting must not reseed or reset existing purchases.

### Step 4: Start the frontend

In another terminal from the repository root:

```bash
cd client
npm ci
npm run dev
```

`npm ci` requires a committed, matching package-lock.json. During initial scaffolding the maintainer will generate that lockfile; subsequent setup and CI use npm ci.

### Step 5: Verify the running application

Open http://localhost:5173. Confirm product and fixed colorway are shown, size availability sums to the displayed total, and buying is disabled before selecting an available size.

Read-only API check, once running:

```bash
curl --fail-with-body http://localhost:8080/inventory
```

The same response should be available through http://localhost:5173/api/inventory. Verify the stock is 100 only on a fresh database; existing local purchases legitimately reduce it.

A purchase smoke check consumes local demo stock. Run it only on disposable development data and verify the reference, selected size, and one decrement. Use the browser recovery workflow rather than starting a new attempt after a timeout.

## 7. Development checks — planned script contract

From server/:

```bash
./mvnw verify
```

This is intended to include backend unit and real-PostgreSQL integration tests. Configure integration-test execution explicitly so verify cannot silently omit them. Testcontainers requires Docker and uses isolated test data rather than the developer's database.

From client/:

```bash
npm run lint
npm run typecheck
npm test -- --run
npm run build
```

These frontend scripts will be created during scaffolding; they do not exist yet. Playwright installation, browser dependencies, end-to-end commands, and managed service startup will be documented once configured. See [test.md](test.md) for required scenarios.

## 8. Stop and resume — planned

Stop frontend and backend foreground processes with Ctrl+C. From the root, stop local database containers with:

```bash
docker compose down
```

With the planned named-volume configuration, down preserves database data. Start again using the same Compose project and volume to retain stock and purchase outcomes. Document the actual volume name after implementation.

Deleting the database volume destroys local stock and purchase history. Reset instructions are intentionally deferred until the configuration exists, and must identify the target volume and environment explicitly. Never use a development reset procedure against production.

## 9. Troubleshooting

| Symptom | Check |
|---|---|
| Java/tooling incompatibility | Compare installed version with pinned project versions and official compatibility requirements |
| Cannot connect to Docker | Start the Docker engine and rerun docker info |
| Port already occupied | Stop the conflicting local service or coordinate port/proxy/datasource changes |
| API cannot connect to database | Database health, published port, database name, and separately exported backend credentials |
| Browser /api request fails | API running on expected port and proxy stripping /api correctly |
| npm ci fails | Lockfile present and matches package.json; use the pinned Node/npm versions |
| Migration fails | Read startup error; do not delete persistent data to hide an unexplained migration problem |
| Stock is below 100 after restart | Expected if previous purchases exist; inspect outcomes rather than reseeding |
| Purchase result is uncertain | Recover with original key/payload; do not submit a fresh purchase intent |

## 10. Setup completion checklist

- Pin compatible runtime/dependency/container versions.
- Generate wrappers, lockfile, example environment file, and ignored-secret rules.
- Verify fresh-clone startup with documented configuration.
- Verify both direct API and browser proxy routes.
- Verify migrations seed once and restart preserves purchases.
- Run the documented frontend and backend checks, including PostgreSQL tests.
- Replace planned/unverified labels only after recording successful execution.

## 11. References and next step

- [Vite getting started and Node requirements](https://vite.dev/guide/)
- [Spring Boot system requirements](https://docs.spring.io/spring-boot/system-requirements.html)
- [System design](design.md)
- [Test plan](test.md)

Deployment follows local implementation → CI/CD → AWS staging and production in one account → blue-green on AWS. There is no local blue-green exercise. See [deployment.md](deployment.md) for environment isolation and release details. No dependencies or services are installed by this documentation step.


## Backend credentials: px100/api/.env

The backend has its own environment files in px100/api/. Keep database settings separate from future frontend configuration in px100/ui/. Never put database passwords in frontend files.

For a fresh checkout:

```bash
cd px100/api
cp .env.example .env
```

Edit .env with your database settings, then start from that same api directory:

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

The local profile imports file:.env as Java properties. Values use unquoted properties syntax; backslashes require escaping. Existing .env settings were preserved during relocation. Do not overwrite an existing configured .env with the example.

POSTGRES_DB names the database; PX100_DB_URL must point to it. POSTGRES_USER and POSTGRES_PASSWORD supply the backend datasource credentials. PostgreSQL must already be running with matching credentials; editing .env does not change an existing database password.

The root .gitignore excludes .env files throughout the repository while allowing .env.example templates. Future ui/.env values must be browser-public configuration only. Docker Compose is not configured yet; its root configuration will need an explicit backend env-file reference rather than assuming it automatically loads api/.env. AWS deployment will provide environment-specific configuration and secrets separately.
