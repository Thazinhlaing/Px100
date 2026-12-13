# Px100

Px100 is a full-stack application for a limited-edition sneaker drop. With only 100 pairs available, it explores how to deliver a clear purchase experience while ensuring concurrent requests never sell more stock than exists.

## Project Goals

- Build a complete vertical slice across frontend, backend, and database.
- Prevent overselling when multiple users purchase simultaneously.
- Give users clear feedback during loading, success, sold-out, and error states.
- Verify stock consistency and race-condition handling through concurrency tests.
- Establish CI/CD and deploy the application on AWS.


## The Scenario

A limited-edition sneaker launches with **100 pairs available**. Multiple users may click **Buy Now** at the same moment.

Each new successful purchase consumes one pair in the selected size and returns a purchase reference. A size may sell out while other sizes remain available. Once all stock is sold, new purchase attempts receive a sold-out response.

- **Initial inventory:** 100 pairs across ten UK sizes.
- **Purchase:** One pair per request, with no payment collected. One pair per request does not mean one pair per person: a guest can make separate purchases.
- **Core rule:** Inventory must never fall below zero. No overselling.


## Technology Stack

| Layer | Technology |
|---|---|
| Frontend | React, TypeScript, Vite, Tailwind CSS |
| Backend | Java, Spring Boot, Spring Security |
| Database and migrations | PostgreSQL 17, Flyway |
| Testing | JUnit |
| CI and code analysis | GitHub Actions, SonarQube Cloud |
| Containers | Docker, Docker Compose, Nginx |
| Production Hosting | AWS EC2, Amazon ECR |

## Frontend

### Product Page

A single sneaker product page displaying:

- Product name and details.
- Items remaining.
- A **Buy Now** button.
- Purchase confirmation with a reference.
- Clear feedback for unavailable stock and request failures.

### Purchase Experience

| State | Expected behavior |
|---|---|
| Loading inventory | Show a loading indicator while fetching availability. |
| Ready | Display remaining stock and allow a purchase attempt. |
| Purchasing | Disable repeated clicks and show progress. |
| Success | Display a confirmed purchase and its reference. |
| Sold out | Display a sold-out message and disable purchasing. |
| Error or uncertain outcome | Explain the issue and provide a safe recovery path. |

The displayed stock represents the latest fetched availability. A purchase is confirmed only after the backend successfully commits it.


## Backend REST API

| Method | Endpoint | Purpose |
|---|---|---|
| `GET` | `/api/v1/inventory` | Return product details and remaining stock by size. |
| `POST` | `/api/v1/buy` | Attempt to buy one pair and return a confirmation or error. |

The API prefix is configured using `api.base-path=/api/v1`.

Purchases require an `Idempotency-Key` UUID header and a JSON body containing `productId`, `size`, and `quantity: 1`. Repeating the same key and payload returns the recorded result without consuming another pair. Reusing the key with a different payload returns a conflict.

## Architecture

1.Architecture Diagram: A simple flowchart or diagram showing how the client, server, and  data store interact. 
2.​Concurrency Strategy: Explain how your backend ensures that two users clicking "Buy" at the exact same millisecond does not result in Inventory: -1. 
3.​Scalability: (Theoretical) If traffic spiked to 1 million users, what one specific change would you make to your architecture to handle the load?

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
| [Setup](docs/setup.md) | Prerequisites, environment configuration, and local run instructions. |
| [System Design](docs/system-design.md) | Architecture, concurrency strategy, API contracts, data model, scalability, and technical decisions. |
| [User Experience](docs/user-experience.md) | Purchase journeys, interface states, accessibility, and error recovery. |
| [deployment.md](docs/deployment.md) | GitHub Actions, ECR image releases, EC2 deployment and Nginx blue-green switching. |


