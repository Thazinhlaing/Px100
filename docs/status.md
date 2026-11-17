Px100 Project Status

Last updated: 17 November 2026

This is a snapshot of the current implementation. Update this document as
features and verification results change.

## Current stage

Local API and UI implementation and core automated verification are complete.
CI is the next step and will be configured manually, step by step.
The prepared CI workflow has not been added to the project or run on GitHub.
AWS deployment and blue-green releases have not been implemented.

## Project structure

```text
Px100/
├── .git/
├── README.md
├── docs/
└── px100/
    ├── api/   # Spring Boot, Java 17, Maven
    └── ui/    # React, TypeScript, Vite, Tailwind CSS, Node.js 24
```

One Git repository contains both applications. Each application has its own
build commands and environment configuration.

## Backend logic

| Area | Current behavior |
| --- | --- |
| Product | One limited-edition sneaker; 100 pairs across ten UK sizes |
| Guest access | No login, user account, or user table |
| Inventory | GET /api/v1/inventory returns product information and stock by size |
| Purchase | POST /api/v1/buy accepts productId, size, and quantity equal to 1 |
| Concurrency | Conditional PostgreSQL update decrements stock only when remaining > 0 |
| Transaction | Key claim, stock reduction, and recorded outcome commit together |
| Duplicate retry | The same idempotency key and payload replay the original result |
| Key conflict | Reusing a key with a different payload returns 409 |
| Sold-out size | Returns 409 without reducing stock |
| Validation | Invalid input returns 400 |
| Errors | API error responses do not expose database details |

The application uses JDBC and Flyway. The API base path is configured through
`api.base-path=/api/v1`.

### Database relationships

- One product has multiple inventory rows, one per size.
- Each inventory row belongs to exactly one product.
- Each purchase attempt references one inventory row through product and size.

```text
product (id)
    │ one to many
    ▼
inventory (product_id, size_code)
    │ one to many
    ▼
purchase_attempt (idempotency_key)
```

Application tables: product, inventory, purchase_attempt.
Flyway also maintains flyway_schema_history.

The purchase attempt's http_status and response_body store the original
HTTP result for replay. They support idempotency; the conditional stock
update and transaction prevent overselling.

### Initial size distribution

| UK size | Pairs |
| --- | ---: |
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
| Total | 100 |

These are initial quantities. Live remaining stock changes as purchases occur.

## Frontend logic

| Condition | Behavior |
| --- | --- |
| Page opens | Load inventory and display loading feedback |
| Inventory load fails | Display an error and retry option |
| Available size selected | Enable Buy Now |
| Purchase starts | Disable purchase interactions and display processing feedback |
| Purchase succeeds | Display reference, refresh stock, and clear size selection |
| Another size selected | Allow a new purchase with a new idempotency key |
| Size sells out during purchase | Display sold-out feedback and refresh stock |
| All stock exhausted | Display Sold out and disable purchasing |
| Purchase outcome uncertain | Block new purchases; allow retry with original key and body |

The latest successful confirmation remains visible while selecting another
size and during subsequent requests. A later successful purchase replaces it.
There is no purchase-history list or session-storage persistence.

### Idempotency key behavior

- Selecting a size does not generate a key.
- Clicking Buy Now for a new purchase generates a UUID.
- Retrying an uncertain purchase reuses the original UUID and request body.
- Refreshing does not itself create a purchase or generate a key.
- Buying again after refresh generates a new key.
- A purchaseId returned by the backend is separate from the idempotency key.

## Automated verification

### Backend: six integration tests

Files:

- px100/api/src/test/java/com/px100/api/BackendIntegrationTests.java
- px100/api/src/test/java/com/px100/api/PostgresTestSupport.java

| Test | Verifies |
| --- | --- |
| Inventory response | Ten sizes, product information, and 100 total pairs |
| Successful purchase | Purchase ID returned; selected size decremented by one |
| Invalid request | Returns 400 without consuming stock |
| Duplicate retry | Same purchase returned; stock reduced only once |
| Last-pair concurrency | Ten competing requests yield one success and nine sold-out outcomes |
| Full-drop concurrency | Exactly 100 purchases succeed; stock is not oversold |

Tests use real PostgreSQL in an isolated temporary schema, leaving demo
inventory unchanged. HTTP tests verify API contracts; concurrency tests use
concurrent calls to the Spring transactional service.

Latest result: six passed; Maven verify succeeded.

### Frontend: two hook tests

File: px100/ui/src/tests/usePurchase.test.ts

| Test | Verifies |
| --- | --- |
| Repeat purchases | Separate purchases use new keys and retain the latest confirmation |
| Uncertain result | New purchases are blocked; retry uses the original key and payload |

Tests mock API calls and do not consume database stock.

Latest result: two passed; production build succeeded.
Lint previously reported one non-blocking warning about inventory state updates
initiated from an effect.

## Run locally

Start Docker Desktop, then start the existing PostgreSQL container:

```bash
docker start px100-postgres-dev
```

In one terminal, run the API:

```bash
cd /Users/thazinhlaing/Documents/airbus/Px100/px100/api
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

In another terminal, run the UI:

```bash
cd /Users/thazinhlaing/Documents/airbus/Px100/px100/ui
nvm use 24
npm run dev
```

Open the URL Vite prints, usually http://localhost:5173.
The local API runs on http://localhost:8081.

Run verification from each application's directory:

```bash
# api/
./mvnw -B -ntp verify
```

```bash
# ui/
npm run lint
npx vitest run src/tests/usePurchase.test.ts
npm run build
```

At this snapshot, package.json does not yet include an npm test script.
The frontend needs its installed dependencies; run npm ci in ui/ for a fresh
checkout. Each application requires its own local .env configuration.

## Limitations and possible enhancements

| Limitation | Possible enhancement |
| --- | --- |
| Multiple purchases allowed per guest | Identity and an explicit per-person purchase policy |
| Refresh loses the latest displayed reference | Persist or provide access to purchase confirmations |
| Refresh loses an uncertain request's key | Persist the pending key and payload; restore safe retries |
| No browser end-to-end automation | Add tests covering the complete UI/API purchase flow |
| No measured high-volume capacity | Run load tests and introduce admission control as needed |
| Simulated purchases only | Add payment and fulfillment workflows |
| No application rate limiting | Add appropriate edge or application-level limits |
| Local implementation only | Add CI, AWS environments, deployment, and blue-green releases |

Refreshing after an uncertain result and then buying again can create a
separate purchase, even if the original purchase committed. Same-page retries
are protected by idempotency. Backend stock integrity still prevents overselling.

The project does not claim one-million-user capacity or production readiness.

## Next steps

1. Manually configure GitHub Actions CI.
2. Run backend verification with a disposable PostgreSQL service.
3. Run UI dependency installation, lint, tests, and build.
4. Commit and push the workflow; inspect its first GitHub run.
5. Plan AWS staging and production deployment.
6. Implement and verify blue-green releases on AWS.

Keep the implementation focused on the agreed requirements. Treat the listed
enhancements as future work, not prerequisites for this assessment's MVP.
