# Px100 — Test plan

Status: Draft for review. No test code has been written or executed. Tool choices below are proposed.

## 1. Purpose and scope

Prove that guests can buy one pair of a selected size with clear feedback, while concurrent requests and retries never oversell inventory.

Scope: one sneaker in one fixed colorway, 100 initial pairs divided by size, simulated purchases, and guest access. There is no payment integration, login, shipping, or color selector to test in this release.

Related: [Requirements](requirements.md), [System design](system-design.md), and [User experience](user-experience.md).

## 2. Testing approach

| Level | Proposed tooling | What it proves |
|---|---|---|
| Backend unit | JUnit and focused test doubles where helpful | Validation and business decisions independent of HTTP |
| Backend integration | Spring Boot tests, Testcontainers, real PostgreSQL | Transactions, SQL constraints, migration behavior, and idempotency |
| Frontend component | Vitest and React Testing Library | Size selection, reducer transitions, and user feedback |
| End-to-end | Playwright with running frontend/API/PostgreSQL | Complete purchase and recovery journeys |
| Load and resilience | k6, subject to tooling confirmation | Capacity, contention, and graceful overload |
| Accessibility | Automated browser checks plus manual keyboard/screen-reader review | Usability beyond purely visual interaction |

Mocks and an in-memory database cannot establish PostgreSQL concurrency correctness. Runtime versions and exact runnable commands will be pinned during implementation and documented in setup.md.

## 3. Fixtures and isolation

- Use disposable PostgreSQL databases or isolated schemas with the actual application migrations.
- Confirm initial size quantities sum to 100. The final size list/allocation is still undecided; test fixtures must not accidentally become an approved product allocation.
- For one-pair scenarios, use a test-only fixture with one pair in a size and coherent initial quantities, or create prior successful purchases against the normal seed. State which baseline applies before asserting conservation totals.
- Reset fixtures between independent scenarios. Never expose reset or failure-injection routes publicly.
- Reuse an idempotency key only when a scenario intentionally tests retries. Use distinct keys for distinct purchase intents.
- Coordinate concurrent workers with a start barrier and independent requests/connections. Avoid an outer test transaction that serializes workers or hides commits.
- Assert database state after workers finish. Capture exceptions from every worker; do not silently count failed workers as sold-out results.
- For correctness tests, remove edge admission limits and provide sufficient processing/time budgets. Test overload behavior separately.
- Run destructive fixtures and write-heavy load tests only against authorized disposable environments, never the live 100-pair drop.

## 4. Integrity assertions

After each completed scenario, verify:

1. Every size has `0 <= remaining <= initial_quantity`.
2. For each size, remaining stock plus distinct successful purchased pairs equals initial stock.
3. On the standard seeded drop, total remaining plus distinct successful purchased pairs equals 100.
4. Each key has at most one durable outcome and at most one purchase reference.
5. Successful outcomes have unique purchase references and quantity one.
6. No committed IN_PROGRESS attempt remains.
7. Inventory totals in each GET response match the sum of the size values in that response.

Count distinct committed purchases, not the number of successful replay responses. Assert no extra stock changes after rejected, rolled-back, or replayed requests.

## 5. API and persistence cases

| ID | Scenario | Expected result |
|---|---|---|
| API-01 | GET on fresh database | Correct product, fixed colorway, size system, size stock, and total 100 |
| API-02 | Purchase one available size | 201, correct size/reference, one decrement in only that size |
| API-03 | Purchase unavailable size while others remain | 409 SIZE_SOLD_OUT; other sizes unchanged |
| API-04 | Purchase after complete sellout | 409 SIZE_SOLD_OUT; GET confirms total zero |
| API-05 | Missing/malformed key, malformed JSON, unsupported product/size, quantity other than one | 400; no attempt or stock change |
| API-06 | Sequential same-key same-payload retry | Original terminal status/body; no additional decrement |
| API-07 | Same key with another supported size | 409 IDEMPOTENCY_KEY_CONFLICT; original outcome unchanged |
| API-08 | Same key with another otherwise valid payload, if product scope later expands | Conflict; extend this case only when additional valid products exist |
| API-09 | Replay earlier success after stock reaches zero | Original success/reference, not sold out |
| API-10 | Replay recorded sold-out result | Same terminal rejection; no decrement |
| API-11 | Restart API against same database | Stock and recorded outcomes preserved |
| API-12 | Run migrations/start application again | No reseeding or inventory reset |
| API-13 | Database unavailable | 503; no false success or zero-stock substitution |
| API-14 | GET while purchases commit | Each response total matches its returned size snapshot |
| API-15 | API response metadata | JSON, no-store, current correlation header, no stack trace/secrets |

Unknown/malformed payload validation may occur before idempotency lookup. Use a different *supported* size for the key-conflict assertion so the request reaches payload comparison.

## 6. Concurrency cases

| ID | Scenario | Required evidence |
|---|---|---|
| CON-01 | 10 distinct simultaneous attempts for one size with one pair | Exactly one success, nine size-sold-out outcomes, zero remaining for that size |
| CON-02 | N distinct simultaneous attempts for a size stocked with S pairs, N > S | Exactly S successes and N-S size-sold-out outcomes |
| CON-03 | Exhaust the full seeded drop across all sizes | Submit more requests per size than that size has stock; exactly 100 distinct successes overall and all sizes zero |
| CON-04 | 20 simultaneous requests with one key and payload | One purchase/decrement; all completed replies replay the same success |
| CON-05 | Same key concurrently with two supported sizes | One payload wins key ownership; the other receives conflict; at most one decrement |
| CON-06 | Parallel attempts for different sizes | Only the requested rows change; all per-size invariants hold |
| CON-07 | Two API processes sharing one PostgreSQL instance | Last-pair and same-key guarantees hold across processes |

An arbitrary mix of 150 requests does not guarantee 100 successes: callers might all choose a size with only ten pairs. CON-03 must explicitly provide enough demand for every size.

Transient timeouts are not counted as sold-out outcomes. Under a bounded contention test that permits them, recover those attempts with their original keys, then assert distinct committed outcomes. Keep a separate controlled test for the exact immediate outcome counts in CON-01 through CON-04.

## 7. Failure and recovery cases

| ID | Injected condition | Expected result |
|---|---|---|
| REC-01 | Exception after decrement, before outcome finalization | Transaction rolls back stock and attempt claim |
| REC-02 | Exception after outcome write, before commit | No stock or success becomes durable |
| REC-03 | Checked exception in transactional service | Configured rollback rule prevents partial commit |
| REC-04 | Response dropped only after verified commit | Same-key retry returns original success; one decrement |
| REC-05 | Owner transaction holding an attempt key rolls back | Competing same-key request can proceed; no stranded claim |
| REC-06 | Inventory lock or pool acquisition exceeds its budget | Bounded retryable failure; same-key recovery preserves invariants |
| REC-07 | Process ends with an open uncommitted transaction | Database rolls it back; same-key retry can resolve safely |
| REC-08 | Process ends after commit, before response | Restart and retry recover the durable outcome |

Use test-only injected collaborators or controlled database/network faults. Verify REC-04 at the commit boundary; merely cancelling a client request does not prove a commit occurred. Integration tests must exercise the Spring-managed service proxy and actual transaction configuration.

## 8. Frontend component cases

| ID | Interaction/state | Expected behavior |
|---|---|---|
| UI-01 | Initial inventory loading | Progress text; no purchase action available |
| UI-02 | Inventory loaded, no size selected | Total and size availability shown; Buy Now disabled |
| UI-03 | Select available size | Explicit selected state; buying enabled |
| UI-04 | Sold-out size | Clearly marked and cannot be selected |
| UI-05 | Fixed colorway | Color label shown; no color selector |
| UI-06 | Double-click Buy Now | One request intent/key; size controls frozen while pending |
| UI-07 | Pending exceeds proposed ten seconds | Waiting explanation; no false failure or reservation claim |
| UI-08 | Confirmed response | Correct reference and size remain visible |
| UI-09 | Selected-size rejection | Refresh stock; allow explicit selection of another available size |
| UI-10 | Entire drop sold out | Buying disabled; existing confirmation preserved |
| UI-11 | GET fails | Retry availability; do not display failure as zero stock |
| UI-12 | Purchase network/server failure | Uncertain outcome; Check purchase reuses exact key/payload |
| UI-13 | 429 with Retry-After | Explain delay and prevent premature retry |
| UI-14 | Size becomes unavailable on refresh | Clear active selection and explain; never silently substitute |
| UI-15 | GET fails after purchase confirmation | Preserve success; show availability problem separately |
| UI-16 | Session storage write fails before POST | Explain inability to preserve recovery; no POST sent |
| UI-17 | Reload with unresolved stored attempt | Restore original size/key before allowing new purchases |
| UI-18 | Corrupt stored data | No automatic new purchase or invented failure outcome |
| UI-19 | Start another purchase after resolution | Explicit action, new selection, new key |
| UI-20 | Key-conflict response | Preserve recovery details; no automatic fresh-key purchase |

Use controlled promises, mock responses, and fake timers for state tests. Assert visible behavior and actual submitted payloads rather than snapshots that simply mirror implementation structure.

## 9. End-to-end journeys

Run a bounded set against the real client/API/database:

1. Guest selects an available size and receives a committed purchase reference.
2. Another client consumes the last pair after page load; the first client receives selected-size sold out and can select another size.
3. A confirmed response is lost; recovery returns the same reference and leaves one decrement.
4. Reload during an unresolved attempt; original key and selected size are recovered.
5. Final pair is purchased; overall sold-out presentation follows refreshed inventory.
6. Inventory refresh fails after success; confirmation stays visible.

Use deterministic fixtures, controlled network conditions, and bounded waits instead of arbitrary sleeps. These tests do not need real payment, email, or login providers.

## 10. Accessibility and responsive checks

Verify semantic headings and size controls, accessible selection/unavailable states, keyboard-only completion, visible focus, meaningful image text, live status announcements, readable contrast, zoom, mobile reflow, touch targets, and reduced motion.

Include a manual screen-reader check for selected-size rejection and purchase recovery. Automated scans alone cannot establish that messages or focus transitions are understandable. Record tested browser/viewports and observations during implementation.

## 11. Load, overload, and resilience

Choose a staging load target after initial capacity measurements. Increase concurrency gradually and record request rate, p50/p95/p99 latency, 429/503 rates, database lock waits, pool acquisition time, CPU, and memory. Distinguish new purchase successes from replay successes and business sold-out outcomes.

Use separate profiles:

- **Purchase contention:** Requests target stocked sizes so the test exercises transactions.
- **Sold-out traffic:** Requests arrive after sellout to measure rejection capacity.
- **Inventory reads:** Many guests view availability without buying.
- **Mixed/retry traffic:** Reads, new purchases, and same-key retries occur together.
- **Overload:** Exhaust controlled capacity and verify bounded waits and graceful rejection.

A fixed drop sells out quickly, so report before-sellout and after-sellout measurements separately. Use disposable, explicitly configured test fixtures for longer capacity runs. Do not add production restocking to support a benchmark. Check all integrity assertions after every run.

No local test establishes million-user readiness. The waiting room is a theoretical architecture proposal, outside implementation scope.

## 12. Security and operational verification

Check invalid/oversized inputs, parameterized database access, public error redaction, rate limits, restricted operational endpoints, production routing/CORS configuration, HTTPS, and absence of database credentials in client assets. Inspect logs to ensure recovery keys and secrets are excluded.

In a non-production environment, verify migration compatibility, restart persistence, readiness behavior during database outage, backup restoration, reconciliation, and application rollback. Do not assume an old backup contains every confirmed purchase; record reconciliation steps before reopening writes.

## 13. CI and release gates

| Gate | Required checks |
|---|---|
| Pull request | Frontend type check/lint/component tests/build; backend build/unit/PostgreSQL integration tests; migrations on a fresh database |
| Integration | Bounded real-stack browser smoke suite and deterministic concurrency cases |
| Staging release | Health/routing checks, same-key recovery, capacity evidence, operational recovery checks as appropriate |
| Production release | Required gates passed, versioned artifact selected, secrets/configuration verified, monitoring and rollback ready |

Do not run purchase smoke tests against the live 100-pair inventory. Use read-only production verification and a separate disposable environment for writes. Full load testing is not required on every commit; repeat it when changes affect capacity assumptions.

## 14. Evidence and exit criteria

For every executed scenario, record commit SHA, environment, tool/runtime versions, fixture stock, concurrency settings, expected/actual outcomes, invariant queries, and relevant logs without secrets. Mark unexecuted checks as not run, never passed.

The release is ready for review when required acceptance scenarios pass, no stock or idempotency violations remain, all committed attempts are terminal, browser recovery works, known limitations are documented, and operational release gates are satisfied.

## 15. Next step

Review [Setup](setup.md): pin compatible runtime versions, define environment configuration, and establish the local workflow. Actual run commands remain unverified until the application is scaffolded.
