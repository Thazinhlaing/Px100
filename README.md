# Px100

**100 pairs. Rule No overselling.**

Px100 is a full-stack application for a limited-edition sneaker drop. With only 100 pairs available, it explores how to deliver a clear purchase experience while ensuring concurrent requests never sell more stock than exists.
- Inventory : 100 times
- Simulated Traffic : multiple users trying to buy at the exact same moment.
- Rule: no overselling  

## Objectives

- Build a complete vertical slice across frontend, backend, and database.
- Prevent overselling when multiple users purchase simultaneously.
- Give users clear feedback during loading, success, sold-out, and error states.
- Verify inventory integrity through concurrency testing especially System Architecture handling data integrity/race condition.
- Establish CI/CD and deploy the application to production.

## The Scenario

A limited-edition sneaker launches with **100 pairs available**. Multiple users may click **Buy Now** at the same moment.

Every confirmed purchase consumes one pair. Once all 100 pairs are sold, subsequent purchase attempts must receive a clear sold-out response.

**Core rule:** Inventory must never fall below zero.

## Planned Technology Stack

| Layer | Technology |
|---|---|
| Frontend | React + TypeScript |
| Backend | Java + Spring Boot |
| Database | PostgreSQL |
| CI/CD | GitHub Actions |
| Production hosting | AWS |

Build tooling and dependency versions will be documented when implementation begins.

## Project status

| Plan | Status |
|---|---|
| Planning and design | Upcoming |
| Implementation | Upcoming |
| Database | Upcoming |
| CI/CD | Upcoming |
| Production hosting | Upcoming |

## Frontend

### A Single Product Page

A single sneaker product page displaying:

- Product name with available size and details.
- Items remaining.
- A **Buy Now** button.
- Purchase confirmation with a reference id.
- Clear feedback for unavailable stock and request failures.

### UX Experience

| State | Expected behavior |
|---|---|
| Loading inventory | Show a loading indicator while fetching availability. |
| Ready | Display remaining stock and allow a purchase attempt. |
| Purchasing | Disable repeated clicks and show progress. |
| Success | Display a confirmed purchase and its reference id. |
| Sold out | Display a sold-out message and disable purchasing. |
| Error or uncertain outcome | Network failure or server error. |


### Backend REST API

| Method | Endpoint | Purpose |
|---|---|---|
| `GET` | `/inventory` | Return the current inventory. |
| `POST` | `/buy` | Decrement stock by 1. return success or failure. |

-- Data Store : Postgres
-- Constraint : handle concurrency. If 10 requests come in when only 1 item remains, only 1 request should succeed.

## Planned Architecture

```mermaid
flowchart LR
    User[User] --> Client[React + TypeScript]
    Client -->|HTTPS REST API| Server[Spring Boot]
    Server -->|Database transaction| Database[(PostgreSQL)]
```

### Inventory Integrity

The planned purchase strategy uses a conditional database update within a transaction. Inventory is decremented only when stock remains, and the purchase record is created within the same transaction.

This makes PostgreSQL responsible for coordinating concurrent inventory updates, including requests from multiple backend instances.

The design will also include idempotency keys so retrying the same purchase attempt does not consume additional stock.

### Scaling Direction

For a theoretical spike of one million users, the proposed architectural addition is a waiting room with controlled admission. It would regulate access to the purchase flow while the database continues to enforce inventory integrity.


## Documentation

| Document | Contents |
|---|---|
| [System Design](docs/design.md) | Architecture, concurrency strategy, API contracts, data model, scalability, and technical decisions. |
| [Setup](docs/setup.md) | Prerequisites, environment configuration, and local run instructions. |
| [User Personas](docs/user-personas.md) | Intended users, their goals, needs, and frustrations. |
| [User Experience](docs/user-experience.md) | Purchase journeys, interface states, accessibility, and error recovery. |

These documents will be added during the planning stage.

## Validation Plan

The application will be checked against the following scenarios:

- With 100 pairs available, concurrent purchase attempts produce no more than 100 confirmed purchases.
- With one pair remaining, 10 concurrent purchase attempts produce exactly one successful purchase.
- Inventory never becomes negative.
- Retrying the same purchase attempt does not create duplicate purchases.
- A failed transaction leaves inventory and purchase records consistent.
- The frontend communicates slow responses, sold-out results, and failures clearly.

## Running Locally

The application has not been implemented yet. Verified backend and frontend run commands will be added to [the setup guide](docs/setup.md) when the projects are initialized.

## CI/CD and Deployment

The planned delivery workflow includes:

1. Automated frontend and backend checks on pull requests.
2. Build verification and concurrency tests.
3. Production configuration and secret management.
4. Deployment health checks, monitoring, and a documented rollback process.

Hosting and deployment details will be selected during system design.
