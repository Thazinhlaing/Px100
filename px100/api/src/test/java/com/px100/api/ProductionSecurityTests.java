package com.px100.api;

import java.net.URI;
import java.net.http.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import static org.assertj.core.api.Assertions.assertThat;

// Intentionally enables docs to prove the security rules deny them outside local.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"springdoc.api-docs.enabled=true", "springdoc.swagger-ui.enabled=true", "server.address=127.0.0.1"})
@ActiveProfiles("test")
class ProductionSecurityTests extends PostgresTestSupport {
    @LocalServerPort int port;

    @Test void nonLocalProfileDeniesSwaggerAndOperationalRoutes() throws Exception {
        var client = HttpClient.newHttpClient();
        for (String path : java.util.List.of("/v3/api-docs", "/swagger-ui/index.html", "/actuator/env", "/admin")) {
            var response = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                    .timeout(java.time.Duration.ofSeconds(15)).GET().build(), HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).as(path).isEqualTo(403);
        }
    }

    @Test void nonLocalProfileStillAllowsInventoryAndMinimalHealth() throws Exception {
        var client = HttpClient.newHttpClient();
        for (String path : java.util.List.of("/api/v1/inventory", "/actuator/health")) {
            var response = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                    .timeout(java.time.Duration.ofSeconds(15)).GET().build(), HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).as(path).isEqualTo(200);
        }
    }
}
