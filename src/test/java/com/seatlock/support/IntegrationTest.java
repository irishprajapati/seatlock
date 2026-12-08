package com.seatlock.support;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Base class for tests that need a real PostgreSQL.
 * <p>
 * No H2 anywhere: the behaviour under test is {@code SELECT ... FOR UPDATE}, partial unique
 * indexes and Flyway - none of which a stand-in database reproduces faithfully.
 * <p>
 * The container is a <em>singleton</em>: started once in a static initialiser and never stopped by
 * JUnit. A {@code @Container} field declared in a shared base class would be stopped after the first
 * test class finished, while Spring's cached application context kept pointing at the dead port.
 * Testcontainers' Ryuk reaper removes it when the JVM exits.
 */
@SpringBootTest(properties = {
        // Not base64 (contains '-'), so JwtProperties uses it as raw UTF-8: 45 bytes, enough for HS256.
        "app.security.jwt.secret=test-only-secret-for-integration-tests-32bytes",
        "app.security.jwt.issuer=seatlock-test",
        // The sweeper is exercised explicitly, never in the background, so timings stay deterministic.
        "app.hold.sweeper-enabled=false",
        // Let every one of the 50 racing threads hold a real connection.
        "spring.datasource.hikari.maximum-pool-size=50"
})
public abstract class IntegrationTest {

    // Testcontainers 2.x: org.testcontainers.postgresql.PostgreSQLContainer is not generic.
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    static {
        POSTGRES.start();
    }

    /**
     * Explicit fallback wiring. {@link ServiceConnection} already points the datasource at the
     * container; declaring the properties as well keeps the tests correct even if that discovery
     * ever stops matching, and makes the dependency impossible to miss.
     */
    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }
}
