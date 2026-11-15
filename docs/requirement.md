# Px100 — Requirements

Status: Draft for review. The product scope below reflects confirmed decisions; implementation has not started.

## 1. Purpose

Build a full-stack application for a limited-edition sneaker drop. The application must provide clear feedback during purchasing and prevent overselling when multiple guests buy simultaneously.

## 2. Confirmed scope

- Project name: **Px100**; intended repository name: `px100`.
- One limited-edition sneaker product.
- **100 pairs in total**, divided among sneaker sizes.
- Simulated purchases: no money is collected and no physical fulfillment occurs.
- Guest access: no registration or login.
- React and TypeScript frontend.
- Java and Spring Boot backend.
- REST endpoints: `GET /inventory` and `POST /buy`.
- Frontend, backend, documentation, testing, CI/CD, and production deployment.

## 3. User roles

### Guest

Can view the sneaker, check availability by size, select an available size, attempt to buy one pair, and receive a purchase reference or clear failure feedback.

### Operator

Maintains configuration, deployment, monitoring, and database recovery through restricted infrastructure access. An administrative UI and public stock-reset endpoint are outside the initial scope.

## 4. Inventory rules

- Each size has its own stock quantity.
- Initial stock across all sizes must total exactly 100 pairs.
- Total remaining stock is calculated from size-level inventory, rather than maintained as an independent counter.
- Each purchase attempt requests exactly one pair in one selected size.
- A purchase can succeed only if the selected size still has stock when the backend processes it.
- Stock for any size must never be negative.
- A size can be sold out while other sizes remain available.
- The product is sold out only when every size has zero stock.
- The initial release has no restocking, cancellations, returns, or inventory resets.
- Initial stock is seeded once on a fresh database. Restarting or redeploying must not reset it.

The supported size range, sizing system, and initial allocation require confirmation. The following is an illustrative allocation, not a final decision:

| UK size | Initial pairs |
|---|---:|
| 6 | 10 |
| 7 | 20 |
| 8 | 30 |
| 9 | 25 |
| 10 | 15 |
| **Total** | **100** |

## 5. Functional requirements

| ID | Requirement | Acceptance criterion |
|---|---|---|
| FR-01 | Display the product | Show sneaker name, image, description, and a clear simulated-purchase notice |
| FR-02 | Display availability | Show total remaining pairs and availability for each supported size |
| FR-03 | Select a size | Require one available size before enabling Buy Now; mark unavailable sizes clearly |
| FR-04 | Purchase one pair | A newly confirmed purchase decreases only the selected size stock by one and returns a purchase reference |
| FR-05 | Explain progress | Show a pending state and disable duplicate submission while the attempt is unresolved |
| FR-06 | Confirm success | Show the confirmed reference and selected size; refresh availability separately |
| FR-07 | Handle size sold out | Explain when the selected size becomes unavailable, refresh stock, and allow another available size after resolving the attempt |
| FR-08 | Handle product sold out | Show an overall sold-out state when total remaining stock is zero |
| FR-09 | Recover from failures | Distinguish inventory-load failure from an uncertain purchase outcome and offer an appropriate retry |
| FR-10 | Make purchase retries safe | Repeating the same attempt key and payload returns its recorded outcome without another stock decrement |
| FR-11 | Recover after refresh | Preserve the unresolved attempt key and payload in session storage and reconcile using the same attempt |
| FR-12 | Persist purchases and inventory | Backend restart preserves confirmed purchases, recorded outcomes, and remaining stock |

## 6. Guest purchase rules

- No account, password, customer profile, or personal information is required.
- A browser-generated idempotency key identifies a purchase attempt, not a guest identity.
- The selected product, size, and quantity are bound to that key. Reusing it with a different payload must be rejected without changing stock.
- Retrying an unresolved purchase must reuse the same key and payload.
- A new purchase intent requires a new key and explicit user action after the previous outcome is resolved.
- One pair per request does **not** mean one pair per person. A guest may intentionally make separate purchases.
- Session storage supports recovery in the same browser tab/session; cross-device history and recovery after storage is lost are outside the initial scope.
- A purchase reference confirms a simulated purchase; it does not establish ownership for real fulfillment.

## 7. API requirements

| Method | Endpoint | Required behavior |
|---|---|---|
| GET | `/inventory` | Return product information, size-level availability, and calculated total remaining stock |
| POST | `/buy` | Accept a product, selected size, quantity of one, and idempotency key; return a confirmed purchase or a documented failure |

The backend must validate product, size, quantity, and key independently of the frontend. Responses must distinguish selected-size sold out, invalid input, key reuse with a different payload, rate limiting, and unavailable service. Exact schemas and HTTP statuses belong in `design.md`.

Inventory responses are snapshots. A displayed positive quantity does not reserve or guarantee a pair. Database failure must not be displayed as zero stock.

## 8. Data integrity requirements

- Concurrent requests must never create more successful purchases than the available stock for any size.
- The inventory change and durable successful purchase outcome must commit together.
- Failure before commit must leave neither a consumed pair nor a confirmed purchase.
- An uncertain response after commit must be recoverable without a second purchase.
- For each size: remaining stock + confirmed purchased pairs = initial stock.
- Across the product: total remaining stock + total confirmed purchased pairs = 100.
- Repeated successful responses for the same key represent one purchase, not multiple purchases.
- Successful responses must only be sent after the purchase transaction commits.

## 9. User experience and accessibility

- Support initial loading, available, purchasing, slow response, confirmed, selected-size sold-out, overall sold-out, error, and uncertain-outcome states.
- Show progress immediately. Proposed slow-response threshold: explain continued waiting after 10 seconds without asserting failure.
- A network timeout must not be presented as proof that no purchase occurred.
- Keep an unresolved purchase separate from a new purchase action.
- Make size selection and purchase controls keyboard accessible with visible focus.
- Provide accessible names and status announcements; do not rely on color or animation alone.
- Support mobile and desktop layouts and reduced-motion preferences.
- After availability changes, revalidate the selected size without silently choosing a different size.

## 10. Security and operational requirements

- Use HTTPS in production and keep database credentials server-side.
- Validate request bodies and bound request sizes, connection pools, and transaction/request durations.
- Apply rate/admission limits for public guest endpoints; these do not guarantee one purchase per person.
- Keep operational controls restricted; expose no public stock reset.
- Do not log secrets or idempotency keys. Use correlation IDs for diagnosis.
- Monitor purchase outcomes, API latency, database failures, and connection pressure.
- Preserve stock across application restarts and deployments.
- Define and verify database backups, restore procedures, and deployment rollback before launch.
- Measure supported traffic capacity before making throughput claims.

## 11. Acceptance scenarios

| ID | Scenario | Expected result |
|---|---|---|
| AC-01 | Load a fresh drop | Size quantities sum to 100 |
| AC-02 | Buy one available size | Exactly one pair is consumed in that size and a reference is returned |
| AC-03 | Send 10 unique concurrent attempts for a size with one pair left | Exactly one succeeds and nine receive size-sold-out results under controlled test capacity |
| AC-04 | Send enough unique concurrent attempts to exhaust every size | Exactly 100 distinct purchases overall; all size stock is zero; no stock is negative |
| AC-05 | Retry one attempt concurrently or after a lost response | One purchase and one decrement; recorded outcome is replayed |
| AC-06 | Reuse a key for a different size | Conflict; no additional decrement |
| AC-07 | Fail the transaction after its stock update | Stock and purchase state both roll back |
| AC-08 | Buy a size that sold out after page load | Clear size-sold-out feedback; other sizes can remain purchasable |
| AC-09 | Restart the backend | Stock and recorded purchase outcomes remain unchanged |
| AC-10 | Refresh during an unresolved purchase | Recover using the stored key and original size without starting a new purchase |
| AC-11 | Lose database connectivity | Clear unavailable/uncertain feedback; no false success or sold-out claim |
| AC-12 | Navigate using a keyboard on a narrow viewport | Size selection, purchase action, and status feedback remain usable |

Concurrency correctness tests use real PostgreSQL and sufficient processing capacity. Separate overload tests may intentionally produce rate-limit or unavailable responses; those must not be miscounted as overselling or confirmed purchases.

## 12. Out of scope

Real payments, shipping, accounts, identity-based purchase limits, shopping carts, multiple sneaker products, refunds, restocking, administrative UI, cross-device purchase history, and an implemented million-user waiting room.

A theoretical scaling proposal remains part of the architecture documentation.

## 13. Technical proposals and open decisions

- Recommended database: PostgreSQL. Confirm before scaffolding.
- Proposed frontend tooling: Vite instead of the original brief's Create React App. Confirm whether CRA is mandatory.
- Confirm supported sneaker sizes, size system, and initial distribution.
- Select final product name, description, and image assets.
- Confirm public repository owner and repository availability.
- Select hosting provider, region, budget, and staging resources.
- Set measurable load targets, performance objectives, backup recovery point, and recovery time objectives before launch.

Layered backend structure, database locking strategy, frontend state management, and API details belong in [the system design](design.md). Existing companion documents may still describe the earlier shared-stock assumption and must be aligned during their individual reviews.

## 14. Definition of done

- Approved scope is implemented and the acceptance scenarios pass.
- Frontend and backend run instructions are verified.
- Required automated checks pass before merge/deployment.
- The app is deployed over HTTPS with verified health checks and monitoring.
- Stock survives restart and deployment without reseeding.
- Backup restore and deployment rollback are exercised outside production.
- Documentation accurately describes implemented behavior and known limitations.
