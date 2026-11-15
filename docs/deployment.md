# CI/CD and production deployment

Status: Draft for review. AWS is the confirmed deployment target, using the existing single AWS account. No cloud resources, workflows, or domains have been configured.

## Agreed delivery sequence

1. Implement and test locally.
2. Set up CI/CD checks, builds, and release artifacts. Prepare deployment workflows; enable cloud deployment only after AWS resources and roles exist.
3. Deploy staging, validate it, then deploy production on AWS.
4. Introduce application blue-green deployment on AWS, verifying it in AWS staging before production.

There is no local blue-green exercise and no separate AWS development environment initially.

## Environments

| Environment | Location | Purpose | Database |
|---|---|---|---|
| dev | Developer computer | Implementation and local checks | Local PostgreSQL |
| staging | Existing AWS account | Release, recovery, and capacity validation | Dedicated staging database |
| prod | Same AWS account | Public simulated-purchase application | Dedicated production database |

Each environment owns an independent drop of 100 pairs allocated by size. Development and staging purchases never consume production inventory. No production data is needed for testing.

Staging and production use separate application resources, databases, secrets, logs, network/security rules, and deployment roles. Naming and tags identify ownership and environment but are not access controls. Use environment-specific infrastructure stacks and scope roles to their resources. The single-account approach is a deliberate learning-project tradeoff with weaker isolation than separate accounts.

Protect the root identity with MFA and use a separate administrative identity for routine operations. CI/CD uses narrowly scoped AWS roles with short-lived credentials through GitHub OIDC, not root keys. Configure each role's trust for the intended repository and GitHub environment. Verify environment protection features available on the GitHub plan.

## Deployment model

Plan for a static React frontend, containerized Spring Boot API, and managed PostgreSQL on AWS. Prefer a single public origin routing `/api` to the backend. Exact compute, routing, database services, infrastructure tooling, region, resource sizes, and budget remain to be selected before provisioning.

The application is a public simulated-purchase demonstration: no real payment or delivery. Initial AWS deployment must work and be observable before adding blue-green complexity.

## Later milestone: blue-green on AWS

Blue and green are application versions inside staging or production, not substitutes for those environments. Within production, both versions share the production database. Staging versions share only the staging database.

Deploy the new version to the inactive target, verify health and compatibility, switch traffic with the chosen AWS deployment mechanism, monitor, and retain the previous version temporarily for rollback. Include connection draining and requests already in flight in release tests. Frontend assets and API contracts must remain compatible with browsers using the earlier frontend.

Use backward-compatible database migrations so both versions work during overlap and rollback. Traffic rollback preserves purchases already committed; it does not rewind the database. This milestone concerns application blue-green delivery, not the distinct Amazon RDS Blue/Green database-upgrade feature.

## CI/CD flow

```mermaid
flowchart LR
    PR[Pull request] --> Checks[Lint / type check / tests / builds]
    Checks --> Merge[Merge to main]
    Merge --> Artifact[Versioned build artifact]
    Artifact --> Staging[Deploy staging and smoke test]
    Staging --> Release[Production release gate]
    Release --> Health[Verify health and purchase flow]
```

GitHub Actions runs required checks with least-privilege permissions. Pull requests do not receive production secrets. Build once and promote the same tested artifact from staging to production, supplying environment-specific runtime configuration. Identify artifacts by commit SHA and immutable digest; avoid rebuilding an untracked latest version. Use a protected production environment and serialize deployments. Repository branch protection depends on available GitHub plan features and must be checked during setup.

## Configuration and migrations

Store database credentials and deployment tokens in secret management; prefer short-lived identity where supported. Validate required configuration on startup. Keep secrets out of bundles and logs. Restrict API database permissions; migrations use a separate controlled credential.

Run migrations once as a release step, before starting the new API version. Use backward-compatible expand/contract changes so old and new processes can overlap. Never reset stock or drop production tables during deployment. Protect seed migrations against repeated application.

## Runtime controls

TLS, database network restrictions, minimal health responses, explicit CORS if needed, request limits, rate/admission controls, bounded database pool, transaction timeouts, and graceful shutdown. Readiness reflects database access and completed migrations; liveness should not cause restart storms during a database outage.

## Monitoring

Track purchase success/sold-out/retryable failure rates, API latency, saturation, database connections and lock waits, and uptime. Logs use correlation IDs and exclude secrets and idempotency keys. Alert thresholds and ownership must be defined from staging measurements. Reconciliation checks verify remaining stock plus confirmed purchases against initial quantities per size and against 100 overall.

## Backups and recovery

Enable managed backups and point-in-time recovery where available. Define RPO and RTO with the chosen provider before launch. Exercise restore into an isolated database and verify stock/purchase invariants. Restoring an old database can forget real successful purchases; reconcile lost outcomes before reopening purchases. For real payments, payment reconciliation is additionally required.

## Rollback

Retain the previous tested artifact. On failed rollout, stop new admission if necessary and redeploy that artifact after checking schema compatibility. Database rollback is not automatic; use a forward fix or a reviewed recovery procedure. Confirm health and inventory integrity before reopening purchases.

## Release acceptance

- Required checks and PostgreSQL concurrency tests pass.
- Hosting, budget, capacity target, and demo scope are recorded.
- HTTPS, secrets, routing, rate limits, and minimal health endpoints are verified.
- Staging smoke and lost-response recovery tests pass.
- Restart preserves inventory; deployment never reseeds stock.
- Backups, restore, monitoring, and rollback have been exercised.
- Production smoke tests avoid consuming the live 100-pair drop; use read-only checks there and a separate test drop for write checks.

## References

- [AWS root-user best practices](https://docs.aws.amazon.com/IAM/latest/UserGuide/root-user-best-practices.html)
- [AWS account isolation](https://docs.aws.amazon.com/accounts/latest/reference/accounts-welcome.html)
- [AWS blue-green schema compatibility](https://docs.aws.amazon.com/whitepapers/latest/blue-green-deployments/best-practices-for-managing-data-synchronization-and-schema-changes.html)

Related: [Local setup](setup.md), [Test plan](test.md), [Implementation plan](implementation-plan.md).


Before AWS deployment, we’ll package the Spring Boot backend into a Docker image. That image becomes the versioned artifact our CI/CD pipeline builds and deploys.

React’s production build consists of static files, which can be hosted separately. PostgreSQL will use a managed database on AWS rather than the local database container.

So our first Docker container will run PostgreSQL, then we’ll containerize the backend once the local application works