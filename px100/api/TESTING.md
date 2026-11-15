# API backend tests

Run from px100/api with the PostgreSQL container running:

```bash
./mvnw -B -ntp verify
```

Tests read the local .env to connect, create a random px100_test_* schema, apply Flyway there, and reset only that schema between purchase cases. Public demo inventory is not reset or purchased. The database user needs permission to create/drop schemas. Normal JVM exit cleans the test schema; abrupt process termination may leave a px100_test_* schema requiring manual cleanup after confirming no tests use it.

For CI or a separate PostgreSQL database, set PX100_TEST_DB_URL, PX100_TEST_DB_USER, and PX100_TEST_DB_PASSWORD. No credentials belong in test source. Tests can run without a .env if these three values are supplied. The existing local profile is retained for local Swagger tests; non-local security rules are checked with a test profile.

Coverage: HTTP inventory, valid and invalid purchases, same-key retry, key/payload mismatch, size sellout, full-drop exhaustion, last-pair contention, simultaneous same-key requests, concurrent conflicting payloads, transaction rollback and outcome-write failure, database error redaction, missing inventory, public route access, denied routes, security headers, and Swagger isolation by profile.

Concurrency uses the actual Spring transactional service and independent worker transactions, not an outer rollback test transaction. HTTP contract tests separately verify routing/validation. The suite does not claim measured production throughput, restart persistence, two-process coordination, or AWS readiness. A repeated HTTP response test simulates retry after response loss; it does not inject a network fault at commit time.

No new production classes or Maven dependencies are introduced by this test addition.
