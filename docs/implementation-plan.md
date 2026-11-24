# Px100 — Implementation plan

Status: Agreed delivery order; detailed tooling and infrastructure decisions remain open. This update creates documentation only.

## Confirmed product baseline

One limited sneaker in one fixed colorway, 100 pairs divided by size, guest access, and simulated purchases. No real payment or fulfillment. Final size system/allocation and colorway remain open.

## Delivery milestones

| Order | Milestone | Deliverables | Exit criterion |
|---|---|---|---|
| 1 | Implement locally | Spring Boot, PostgreSQL migrations, inventory and transactional purchase API, React UI, safe retries, concurrency/browser checks | Reproducible local setup and required correctness tests pass |
| 2 | CI/CD | GitHub Actions checks, versioned artifacts, environment-specific release workflow definitions | CI passes and artifacts are traceable; AWS deployment jobs await infrastructure/roles |
| 3 | Deploy on AWS | Staging then production within the existing account, independent databases/resources/secrets, restricted roles, health checks, monitoring, backups | Staging validates the release; same artifact reaches production and operational checks pass |
| 4 | Blue-green on AWS | Inactive target deployment, traffic switching, draining, compatibility checks, monitoring, rollback | Demonstrated on AWS staging before production; purchase data remains intact |

No local blue-green practice. Development remains local initially. Stage 3 establishes working deployments before stage 4 changes the deployment strategy.

## First implementation task after documentation review

Scaffold the Spring Boot service and PostgreSQL migrations, then implement GET /inventory and POST /buy for selected-size stock and durable idempotency. Prove the last-pair race and safe retries against real PostgreSQL before connecting the React purchase experience.

## Decisions before scaffolding

Confirm PostgreSQL, Vite versus the original brief's Create React App, compatible runtime versions, and the initial size allocation/colorway. Use root-level client/ and server/ folders. AWS service selection, region, budget, capacity, and recovery objectives must be resolved before provisioning.

## Environment and release policy

Use one AWS account initially, with independent staging and production resources, permissions, configuration, and data. Promote the same tested artifact from staging to production. Blue and green share a database only within their own environment. Keep database changes compatible with overlapping application versions.

## Documentation maintenance

Replace proposed commands with verified ones after execution, record versions and deployment endpoints, link test evidence to commits, and keep the README aligned. Design documentation alone does not establish completion.

Related: [Requirements](requirements.md), [System design](system-design.md), [Test plan](test.md), [Setup](setup.md), [Deployment](deployment.md).
