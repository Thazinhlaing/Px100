package com.px100.api;

import java.net.URI;
import java.net.http.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;
import com.px100.api.dto.BuyRequest;
import com.px100.api.exceptions.PurchaseException;
import com.px100.api.models.PurchaseAttempt;
import com.px100.api.services.*;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("local")
class BackendIntegrationTests extends PostgresTestSupport {
    @Autowired PurchaseService purchases;
    @Autowired InventoryService inventory;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactions;
    @Autowired JsonMapper json;
    @LocalServerPort int port;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(java.time.Duration.ofSeconds(5)).build();

    @BeforeEach
    void resetOnlyTheIsolatedSchema() {
        String schema = jdbc.queryForObject("SELECT current_schema()", String.class);
        assertThat(schema).startsWith("px100_test_");
        jdbc.update("DELETE FROM purchase_attempt");
        jdbc.update("UPDATE inventory SET remaining = initial_quantity");
    }

    BuyRequest request(String size) { return new BuyRequest("px100-sneaker", size, 1); }
    int remaining(String size) {
        return jdbc.queryForObject("SELECT remaining FROM inventory WHERE product_id = 'px100-sneaker' AND size_code = ?", Integer.class, size);
    }
    int successful() { return jdbc.queryForObject("SELECT count(*) FROM purchase_attempt WHERE status = 'SUCCESS'", Integer.class); }

    void assertInvariants() {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM inventory WHERE remaining < 0 OR remaining > initial_quantity", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM purchase_attempt WHERE status = 'IN_PROGRESS'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM inventory i WHERE i.remaining + (
                    SELECT count(*) FROM purchase_attempt a WHERE a.product_id = i.product_id
                    AND a.size_code = i.size_code AND a.status = 'SUCCESS') <> i.initial_quantity
                """, Integer.class)).isZero();
    }

    @Test void inventoryHttpResponseHasProductSizesAndConsistentTotal() throws Exception {
        var response = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/inventory")).GET().build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        var body = json.readValue(response.body(), com.px100.api.dto.InventoryResponse.class);
        assertThat(body.remaining()).isEqualTo(100);
        assertThat(body.remaining()).isEqualTo(body.sizes().stream().mapToInt(s -> s.remaining()).sum());
        assertThat(body.colorway()).isEqualTo("Phantom Black");
        assertThat(body.sizes().stream().map(s -> s.size())).containsExactly("6", "7", "8", "9", "10");
    }

    @Test void httpPurchaseAndLostResponseRetryReturnTheSamePurchase() throws Exception {
        String key = UUID.randomUUID().toString();
        var first = post(key, "{\"productId\":\"px100-sneaker\",\"size\":\"8\",\"quantity\":1}");
        var retry = post(key, "{\"productId\":\"px100-sneaker\",\"size\":\"8\",\"quantity\":1}");
        assertThat(first.statusCode()).isEqualTo(201);
        assertThat(retry.statusCode()).isEqualTo(201);
        assertThat(retry.body()).isEqualTo(first.body());
        assertThat(json.readTree(first.body()).get("purchaseId").stringValue()).isNotBlank();
        assertThat(remaining("8")).isEqualTo(29);
        assertThat(successful()).isEqualTo(1);
        assertInvariants();
    }

    @Test void invalidHttpRequestsNeverConsumeStock() throws Exception {
        assertThat(post("not-a-uuid", "{\"productId\":\"px100-sneaker\",\"size\":\"8\",\"quantity\":1}").statusCode()).isEqualTo(400);
        assertThat(post(UUID.randomUUID().toString(), "{\"productId\":\"px100-sneaker\",\"size\":\"8\",\"quantity\":2}").statusCode()).isEqualTo(400);
        assertThat(post(UUID.randomUUID().toString(), "{\"productId\":\"px100-sneaker\",\"size\":\"99\",\"quantity\":1}").statusCode()).isEqualTo(400);
        var missing = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/buy"))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString("{}")).build();
        assertThat(client.send(missing, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(400);
        assertThat(inventory.getInventory().remaining()).isEqualTo(100);
        assertThat(successful()).isZero();
    }

    @Test void keyCannotBeReusedForAnotherSize() {
        UUID key = UUID.randomUUID();
        purchases.buy(key, request("8"));
        assertThatThrownBy(() -> purchases.buy(key, request("9")))
                .isInstanceOfSatisfying(PurchaseException.class, ex -> assertThat(ex.getCode()).isEqualTo("IDEMPOTENCY_KEY_CONFLICT"));
        assertThat(remaining("9")).isEqualTo(25);
        assertInvariants();
    }

    @Test void tenRequestsForLastPairProduceOneSuccess() throws Exception {
        // Consume 29 pairs normally to preserve conservation assertions.
        for (int i = 0; i < 29; i++) purchases.buy(UUID.randomUUID(), request("8"));
        var outcomes = concurrent(Collections.nCopies(10, request("8")), false);
        assertThat(outcomes.stream().filter(o -> o.httpStatus() == 201).count()).isEqualTo(1);
        assertThat(outcomes.stream().filter(o -> o.httpStatus() == 409).count()).isEqualTo(9);
        assertThat(remaining("8")).isZero();
        assertInvariants();
    }

    @Test void oneHundredPairsCannotBeOversoldAcrossSizes() throws Exception {
        var requests = new ArrayList<BuyRequest>();
        for (String size : List.of("6", "7", "8", "9", "10")) {
            for (int i = 0; i < 35; i++) requests.add(request(size));
        }
        var outcomes = concurrent(requests, false);
        assertThat(outcomes.stream().filter(o -> o.httpStatus() == 201).count()).isEqualTo(100);
        assertThat(outcomes.stream().filter(o -> o.httpStatus() == 409).count()).isEqualTo(75);
        assertThat(successful()).isEqualTo(100);
        assertThat(inventory.getInventory().remaining()).isZero();
        assertInvariants();
    }

    @Test void concurrentSameKeyRequestsConsumeOnePair() throws Exception {
        var outcomes = concurrent(Collections.nCopies(20, request("8")), true);
        assertThat(outcomes.stream().map(PurchaseAttempt::responseBody).distinct().count()).isEqualTo(1);
        assertThat(outcomes).allSatisfy(o -> assertThat(o.httpStatus()).isEqualTo(201));
        assertThat(remaining("8")).isEqualTo(29);
        assertThat(successful()).isEqualTo(1);
        assertInvariants();
    }

    @Test void rollbackAfterOutcomeWriteRestoresStockAndRemovesAttempt() {
        UUID key = UUID.randomUUID();
        var transaction = new TransactionTemplate(transactions);
        assertThatThrownBy(() -> transaction.execute(status -> {
            purchases.buy(key, request("8"));
            throw new IllegalStateException("Injected failure before transaction commit");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(remaining("8")).isEqualTo(30);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM purchase_attempt WHERE idempotency_key = ?", Integer.class, key)).isZero();
        assertInvariants();
    }

    @Test void confirmedPurchaseReplaysAfterSizeSellsOut() {
        UUID key = UUID.randomUUID();
        var original = purchases.buy(key, request("6"));
        for (int i = 0; i < 9; i++) purchases.buy(UUID.randomUUID(), request("6"));
        assertThat(purchases.buy(key, request("6"))).isEqualTo(original);
        UUID rejectedKey = UUID.randomUUID();
        var rejected = purchases.buy(rejectedKey, request("6"));
        assertThat(rejected.httpStatus()).isEqualTo(409);
        assertThat(purchases.buy(rejectedKey, request("6"))).isEqualTo(rejected);
        assertThat(remaining("7")).isEqualTo(20);
        assertInvariants();
    }


    @Test void securityAllowsGuestReadsAndDeniesUnapprovedRoutes() throws Exception {
        for (String path : List.of("/api/v1/inventory", "/actuator/health")) {
            assertThat(get(path).statusCode()).as(path).isEqualTo(200);
        }
        for (String path : List.of("/admin", "/actuator/env", "/api/v1/buy")) {
            assertThat(get(path).statusCode()).as(path).isEqualTo(403);
        }
        assertThat(get("/api/v1/inventory").headers().firstValue("X-Content-Type-Options")).contains("nosniff");
        assertThat(inventory.getInventory().remaining()).isEqualTo(100);
    }

    @Test void malformedAndMissingFieldsReturnControlledValidationErrors() throws Exception {
        for (String body : List.of("{", "{}", "{\"productId\":\"px100-sneaker\",\"size\":\"8\",\"quantity\":null}",
                "{\"productId\":\"px100-sneaker\",\"size\":\"8\",\"quantity\":0}")) {
            var response = post(UUID.randomUUID().toString(), body);
            assertThat(response.statusCode()).isEqualTo(400);
            assertThat(json.readTree(response.body()).get("code").stringValue()).isEqualTo("INVALID_REQUEST");
        }
        assertThat(inventory.getInventory().remaining()).isEqualTo(100);
        assertThat(successful()).isZero();
    }

    @Test void httpSameKeyDifferentPayloadReturnsConflictWithoutExtraPurchase() throws Exception {
        String key = UUID.randomUUID().toString();
        assertThat(post(key, json.writeValueAsString(request("8"))).statusCode()).isEqualTo(201);
        var conflict = post(key, json.writeValueAsString(request("9")));
        assertThat(conflict.statusCode()).isEqualTo(409);
        assertThat(json.readTree(conflict.body()).get("code").stringValue()).isEqualTo("IDEMPOTENCY_KEY_CONFLICT");
        assertThat(remaining("8")).isEqualTo(29);
        assertThat(remaining("9")).isEqualTo(25);
        assertInvariants();
    }

    @Test void sameKeyWithTwoConcurrentSizesHasOneWinner() throws Exception {
        var requests = new ArrayList<BuyRequest>();
        for (int i = 0; i < 10; i++) requests.add(request(i % 2 == 0 ? "8" : "9"));
        var executor = Executors.newFixedThreadPool(10);
        var start = new CountDownLatch(1);
        UUID key = UUID.randomUUID();
        try {
            var futures = requests.stream().map(request -> executor.submit(() -> {
                start.await();
                try { return purchases.buy(key, request).httpStatus(); }
                catch (com.px100.api.exceptions.PurchaseException ex) {
                    assertThat(ex.getCode()).isEqualTo("IDEMPOTENCY_KEY_CONFLICT");
                    return ex.getStatus().value();
                }
            })).toList();
            start.countDown();
            var results = new ArrayList<Integer>();
            for (var future : futures) results.add(future.get(60, TimeUnit.SECONDS));
            assertThat(results).containsOnly(201, 409);
            assertThat(results.stream().filter(status -> status == 201).count()).isEqualTo(5);
            assertThat(successful()).isEqualTo(1);
            assertInvariants();
        } finally {
            executor.shutdownNow();
            assertThat(executor.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test void outcomeWriteFailureRollsBackEarlierStockDecrement() {
        // A trigger injects a database failure only in the disposable test schema.
        jdbc.execute("""
                CREATE FUNCTION fail_purchase_completion() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN RAISE EXCEPTION 'test-only injected failure'; END;
                $$
                """);
        try {
            jdbc.execute("CREATE TRIGGER fail_completion BEFORE UPDATE ON purchase_attempt FOR EACH ROW EXECUTE FUNCTION fail_purchase_completion()");
            UUID key = UUID.randomUUID();
            assertThatThrownBy(() -> purchases.buy(key, request("8")))
                    .isInstanceOf(org.springframework.dao.DataAccessException.class);
            assertThat(remaining("8")).isEqualTo(30);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM purchase_attempt WHERE idempotency_key = ?", Integer.class, key)).isZero();
            assertInvariants();
        } finally {
            jdbc.execute("DROP TRIGGER IF EXISTS fail_completion ON purchase_attempt");
            jdbc.execute("DROP FUNCTION IF EXISTS fail_purchase_completion()");
        }
    }

    @Test void missingInventoryIsUnavailableInsteadOfSoldOut() throws Exception {
        jdbc.execute("ALTER TABLE inventory RENAME TO inventory_test_hidden");
        try {
            var response = get("/api/v1/inventory");
            assertThat(response.statusCode()).isEqualTo(503);
            var body = json.readTree(response.body());
            assertThat(body.get("code").stringValue()).isEqualTo("SERVICE_UNAVAILABLE");
            assertThat(response.body()).doesNotContain("inventory_test_hidden", "SELECT", "jdbc:", "password");
        } finally {
            jdbc.execute("ALTER TABLE inventory_test_hidden RENAME TO inventory");
        }
    }

    @Test void absentSizeConfigurationReturnsUnavailable() throws Exception {
        jdbc.update("DELETE FROM inventory");
        try {
            var response = get("/api/v1/inventory");
            assertThat(response.statusCode()).isEqualTo(503);
            assertThat(json.readTree(response.body()).get("code").stringValue()).isEqualTo("SERVICE_UNAVAILABLE");
        } finally {
            jdbc.update("""
                    INSERT INTO inventory(product_id, size_code, initial_quantity, remaining)
                    VALUES ('px100-sneaker','6',10,10), ('px100-sneaker','7',20,20),
                    ('px100-sneaker','8',30,30), ('px100-sneaker','9',25,25), ('px100-sneaker','10',15,15)
                    """);
        }
    }

    private HttpResponse<String> get(String path) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(java.time.Duration.ofSeconds(15)).GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String key, String body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/buy"))
                .timeout(java.time.Duration.ofSeconds(15))
                .header("Content-Type", "application/json").header("Idempotency-Key", key)
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private List<PurchaseAttempt> concurrent(List<BuyRequest> requests, boolean sameKey) throws Exception {
        var executor = Executors.newFixedThreadPool(16);
        var start = new CountDownLatch(1);
        UUID sharedKey = UUID.randomUUID();
        try {
            var futures = requests.stream().map(request -> executor.submit(() -> {
                start.await();
                return purchases.buy(sameKey ? sharedKey : UUID.randomUUID(), request);
            })).toList();
            start.countDown();
            var results = new ArrayList<PurchaseAttempt>();
            for (var future : futures) results.add(future.get(60, TimeUnit.SECONDS));
            return results;
        } finally {
            executor.shutdownNow();
            if (!executor.awaitTermination(10, TimeUnit.SECONDS)) throw new IllegalStateException("Test workers did not stop");
        }
    }
}
