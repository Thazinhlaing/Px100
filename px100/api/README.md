# Px100 API

Java 17, Spring Boot 4.1.2, Maven Wrapper, PostgreSQL, Flyway, and springdoc Swagger UI.

From Px100/px100/api:

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

Local configuration currently selects port 8081. Swagger UI: http://localhost:8081/swagger-ui.html. Health: http://localhost:8081/actuator/health.

## GET /inventory

Returns product details (including fixed colorway), initial total, calculated remaining total, and size/remaining entries ordered numerically. Reads all inventory rows in one database statement. A stock snapshot does not reserve a pair. Database failures or missing seed data return 503, rather than zero inventory. Responses use Cache-Control: no-store.

```bash
curl --fail-with-body http://localhost:8081/inventory
```

## Verification

```bash
./mvnw verify
```

Current integration tests require the local PostgreSQL datasource and applied Flyway seed. They read inventory without resetting it or making purchases. Replace this local-database dependency with disposable PostgreSQL tests before CI/CD. Production must not use the local profile. Keep credentials in environment variables rather than committed properties.

POST /buy and concurrency tests are the next implementation stage.

## Backend environment files

Keep backend configuration in this directory's .env (ignored by Git). For a new checkout, copy .env.example to .env and enter database credentials. The local profile imports this file when Maven runs from this api directory. Frontend environment files belong separately in ui/ and must not contain database secrets.
