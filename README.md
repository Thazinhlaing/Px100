# Px100

**100 pairs. No overselling.**

Px100 is a full-stack application for a limited-edition sneaker drop. It provides a single product page and protects inventory when multiple guests attempt to buy at the same time.

- **Initial inventory:** 100 pairs across ten UK sizes.
- **Purchase:** One pair per request, with no payment collected.
- **Core rule:** Stock must never fall below zero.

## Objectives

- Build a complete application across frontend, backend, and database.
- Prevent overselling under concurrent purchase requests.
- Provide clear loading, success, sold-out, and error feedback.
- Check stock consistency and race conditions through concurrency tests.
- Use CI/CD tooling and deploy the application on AWS.

## The Scenario

A limited-edition sneaker launches with **100 pairs available**. Multiple users may click **Buy Now** at the same moment.

Each new successful purchase consumes one pair in the selected size and returns a purchase reference. A size may sell out while other sizes remain available. Once all stock is sold, new purchase attempts receive a sold-out response.

Purchases are simulated and open to guests. One pair per request does not mean one pair per person: a guest can make separate purchases.

## Technology Stack

| Layer | Technology |
|---|---|
| Frontend | React, TypeScript, Vite, Tailwind CSS |
| Backend | Java 17, Spring Boot, Spring Security |
| Database access | Spring JDBC (`JdbcClient`) |
| Database and migrations | PostgreSQL 17, Flyway |
| Testing | JUnit with PostgreSQL, Vitest |
| CI and code analysis | GitHub Actions, SonarQube Cloud |
| Containers | Docker, Docker Compose, Nginx |
| Hosting and image registry | AWS EC2, Amazon ECR |

## Project Status

| Area | Status |
|---|---|
| Frontend and API | Core functionality implemented |
| Database | Schema, stock constraints, and initial data implemented |
| Automated tests | Backend integration/concurrency and frontend purchase-hook tests implemented |
| CI | GitHub Actions checks and Docker builds configured |
| Image release | Manual GitHub Actions workflow publishes images to ECR |
| Production deployment | Manually deployed on EC2; Nginx blue-green switching exercised |

The current deployment uses HTTP. HTTPS and further operational improvements remain follow-up work.

## Frontend

### Single Product Page

- Product name, image, description, and available sizes.
- Total pairs remaining and sold-out sizes.
- A **Buy Now** button.
- Purchase confirmation with the selected size and reference ID.
- Clear feedback for loading, unavailable stock, and request failures.

### User Experience

| State | Behavior |
|---|---|
| Loading inventory | Show a spinner while fetching availability. |
| Ready | Allow an available size to be selected before enabling Buy Now. |
| Purchasing | Disable repeated submissions and show progress. |
| Success | Display the purchase reference, clear the selection, and refresh inventory. |
| Selected size sold out | Explain the result, refresh inventory, and allow another available size. |
| All sizes sold out | Display Sold out and disable new purchases. |
| Inventory error | Show an error and an option to retry loading inventory. |
| Uncertain purchase outcome | Keep the original key and request; use the main button to retry the same attempt. |

Displayed stock is the latest fetched snapshot, not a reservation. Pending attempts and confirmations are held in memory and are lost if the page is refreshed.

## Backend REST API

| Method | Endpoint | Purpose |
|---|---|---|
| `GET` | `/api/v1/inventory` | Return product details and remaining stock by size. |
| `POST` | `/api/v1/buy` | Attempt to buy one pair and return a confirmation or error. |

The API prefix is configured using `api.base-path=/api/v1`.

Purchases require an `Idempotency-Key` UUID header and a JSON body containing `productId`, `size`, and `quantity: 1`. Repeating the same key and payload returns the recorded result without consuming another pair. Reusing the key with a different payload returns a conflict.

## Architecture

```mermaid
flowchart LR
    User[User] --> Client[React + TypeScript]
    Client -->|HTTP REST API| Server[Spring Boot]
    Server -->|Database transaction| Database[(PostgreSQL)]
```

The backend is one application with controller, service, and repository layers. Controllers handle HTTP requests, services coordinate business logic and transactions, and repositories execute parameterised SQL.

### Inventory Integrity

The purchase service uses a conditional database update that decrements stock only when `remaining > 0`. PostgreSQL coordinates concurrent updates to the same size row. If ten requests compete for one remaining pair, only one can consume it.

Claiming the idempotency key, updating stock, and recording the outcome happen within the same transaction. A failure before commit rolls back these changes together. Database constraints also prevent negative stock.

The unique idempotency key prevents duplicate processing of the same attempt. It protects retries; the conditional stock update protects inventory when different attempts compete.

### Scaling Direction

A waiting room with controlled admission is a proposed approach for a much larger traffic spike. It would limit requests entering the purchase flow while PostgreSQL continues to enforce stock integrity. This is a future design option, not an implemented feature or a claim of million-user capacity.

## Documentation

| Document | Contents |
|---|---|
| [System Design](docs/system-design.md) | Architecture, concurrency strategy, API contracts, data model, scalability, and technical decisions. |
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
