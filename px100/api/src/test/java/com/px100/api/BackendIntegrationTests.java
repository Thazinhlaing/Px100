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
import tools.jackson.databind.json.JsonMapper;
import com.px100.api.dto.BuyRequest;
import com.px100.api.models.PurchaseAttempt;
import com.px100.api.services.*;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("local")
class BackendIntegrationTests extends PostgresTestSupport {
    @Autowired PurchaseService purchases;
    @Autowired InventoryService inventory;
    @Autowired JdbcTemplate jdbc;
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
        assertThat(body.colorway()).isEqualTo("Phantom Pink");
        assertThat(body.sizes().stream().map(s -> s.size())).containsExactly("5", "5.5", "6", "6.5", "7", "7.5", "8", "8.5", "9", "10");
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

    @Test void tenRequestsForLastPairProduceOneSuccess() throws Exception {
        // Leave one pair using actual purchases.
        int toConsume = remaining("8") - 1;
        for (int i = 0; i < toConsume; i++) purchases.buy(UUID.randomUUID(), request("8"));
        var outcomes = concurrent(Collections.nCopies(10, request("8")));
        assertThat(outcomes.stream().filter(o -> o.httpStatus() == 201).count()).isEqualTo(1);
        assertThat(outcomes.stream().filter(o -> o.httpStatus() == 409).count()).isEqualTo(9);
        assertThat(remaining("8")).isZero();
        assertInvariants();
    }

    @Test void oneHundredPairsCannotBeOversoldAcrossSizes() throws Exception {
        var requests = new ArrayList<BuyRequest>();
        for (String size : List.of("5", "5.5", "6", "6.5", "7", "7.5", "8", "8.5", "9", "10")) {
            for (int i = 0; i < 35; i++) requests.add(request(size));
        }
        var outcomes = concurrent(requests);
        assertThat(outcomes.stream().filter(o -> o.httpStatus() == 201).count()).isEqualTo(100);
        assertThat(outcomes.stream().filter(o -> o.httpStatus() == 409).count()).isEqualTo(250);
        assertThat(successful()).isEqualTo(100);
        assertThat(inventory.getInventory().remaining()).isZero();
        assertInvariants();
    }

    @Test void successfulPurchaseDecrementsSelectedSize() throws Exception {
        int before = remaining("8");
        var response = post(UUID.randomUUID().toString(), json.writeValueAsString(request("8")));
        assertThat(response.statusCode()).isEqualTo(201);
        var body = json.readValue(response.body(), com.px100.api.dto.BuyResponse.class);
        assertThat(body.purchaseId()).isNotNull();
        assertThat(body.size()).isEqualTo("8");
        assertThat(body.quantity()).isEqualTo(1);
        assertThat(body.sizeRemainingAfterPurchase()).isEqualTo(before - 1);
        assertThat(remaining("8")).isEqualTo(before - 1);
        assertThat(successful()).isEqualTo(1);
        assertInvariants();
    }

    @Test void retryReturnsSamePurchaseWithoutDecrementingAgain() throws Exception {
        int before = remaining("8");
        String key = UUID.randomUUID().toString();
        String body = json.writeValueAsString(request("8"));
        var first = post(key, body);
        var retry = post(key, body);
        assertThat(first.statusCode()).isEqualTo(201);
        assertThat(retry.statusCode()).isEqualTo(201);
        assertThat(retry.body()).isEqualTo(first.body());
        assertThat(remaining("8")).isEqualTo(before - 1);
        assertThat(successful()).isEqualTo(1);
        assertInvariants();
    }

    private HttpResponse<String> post(String key, String body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/buy"))
                .timeout(java.time.Duration.ofSeconds(15))
                .header("Content-Type", "application/json").header("Idempotency-Key", key)
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private List<PurchaseAttempt> concurrent(List<BuyRequest> requests) throws Exception {
        var executor = Executors.newFixedThreadPool(16);
        var start = new CountDownLatch(1);
        try {
            var futures = requests.stream().map(request -> executor.submit(() -> {
                start.await();
                return purchases.buy(UUID.randomUUID(), request);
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
