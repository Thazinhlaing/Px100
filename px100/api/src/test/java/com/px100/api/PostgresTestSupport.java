package com.px100.api;

import java.io.Reader;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** One random, isolated schema per test JVM; never resets the public demo drop. */
public abstract class PostgresTestSupport {
    private static final Properties LOCAL = loadLocal();
    private static final String URL = setting("PX100_TEST_DB_URL", "PX100_DB_URL");
    private static final String USER = setting("PX100_TEST_DB_USER", "POSTGRES_USER");
    private static final String PASSWORD = setting("PX100_TEST_DB_PASSWORD", "POSTGRES_PASSWORD");
    private static final String SCHEMA = "px100_test_" + UUID.randomUUID().toString().replace("-", "");
    private static boolean initialized;

    private static Properties loadLocal() {
        Properties p = new Properties();
        Path file = Path.of(".env");
        if (Files.exists(file)) {
            try (Reader reader = Files.newBufferedReader(file)) { p.load(reader); }
            catch (Exception ex) { throw new IllegalStateException("Cannot read local test database configuration"); }
        }
        return p;
    }

    private static String setting(String testKey, String localKey) {
        String value = System.getenv(testKey);
        if (value == null) value = System.getenv(localKey);
        if (value == null) value = LOCAL.getProperty(localKey);
        if (value == null || value.isBlank()) throw new IllegalStateException("Missing database setting: " + testKey);
        return value;
    }

    private static synchronized void initialize() {
        if (initialized) return;
        try (Connection c = DriverManager.getConnection(URL, USER, PASSWORD); Statement s = c.createStatement()) {
            s.execute("CREATE SCHEMA " + SCHEMA);
        } catch (SQLException ex) {
            throw new IllegalStateException("Test PostgreSQL is unavailable or cannot create an isolated schema");
        }
        initialized = true;
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try (Connection c = DriverManager.getConnection(URL, USER, PASSWORD); Statement s = c.createStatement()) {
                s.execute("DROP SCHEMA IF EXISTS " + SCHEMA + " CASCADE");
            } catch (SQLException ex) {
                System.err.println("Test schema cleanup incomplete: " + SCHEMA);
            }
        }));
    }

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) {
        initialize();
        properties.add("spring.flyway.create-schemas", () -> "false");
        properties.add("spring.datasource.url", () -> URL + (URL.contains("?") ? "&" : "?") + "currentSchema=" + SCHEMA);
        properties.add("spring.datasource.username", () -> USER);
        properties.add("spring.datasource.password", () -> PASSWORD);
        properties.add("spring.flyway.schemas", () -> SCHEMA);
        properties.add("spring.flyway.default-schema", () -> SCHEMA);
        properties.add("spring.datasource.hikari.maximum-pool-size", () -> "12");
        properties.add("spring.datasource.hikari.connection-timeout", () -> "10000");
    }
}
