package com.hafiz.disputeresolver.support;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Plain unit test (no Spring), so it runs even when DB_URL is unset or wrong.
class TestDatabaseGuardTests {

    @Test
    void allowsADedicatedTestDatabase() {
        assertThatCode(() -> TestDatabaseGuard.requireTestDatabase(
                "jdbc:postgresql://localhost:5432/dispute_resolver_test")).doesNotThrowAnyException();
        assertThatCode(() -> TestDatabaseGuard.requireTestDatabase(
                "jdbc:postgresql://localhost:5432/dispute_resolver_test?sslmode=disable")).doesNotThrowAnyException();
    }

    @Test
    void refusesAMissingUrl() {
        assertThatThrownBy(() -> TestDatabaseGuard.requireTestDatabase(null))
                .hasMessageContaining("DB_URL is not set");
        assertThatThrownBy(() -> TestDatabaseGuard.requireTestDatabase("  "))
                .hasMessageContaining("DB_URL is not set");
    }

    @Test
    void refusesTheNormalAppDatabase() {
        assertThatThrownBy(() -> TestDatabaseGuard.requireTestDatabase("jdbc:postgresql://localhost:5432/disputes"))
                .hasMessageContaining("`disputes`")
                .hasMessageContaining("Nothing has been changed");
    }

    @Test
    void refusesTheDemoDatabase() {
        assertThatThrownBy(() -> TestDatabaseGuard.requireTestDatabase(
                "jdbc:postgresql://127.0.0.1:5433/dispute_resolver_demo"))
                .hasMessageContaining("`dispute_resolver_demo`");
    }

    @Test
    void refusesANameThatOnlyContainsTest() {
        assertThatThrownBy(() -> TestDatabaseGuard.requireTestDatabase(
                "jdbc:postgresql://localhost:5432/test_disputes"))
                .hasMessageContaining("not a dedicated test database");
    }

    @Test
    void refusesANonPostgresUrl() {
        assertThatThrownBy(() -> TestDatabaseGuard.requireTestDatabase("jdbc:h2:mem:something_test"))
                .hasMessageContaining("not a PostgreSQL JDBC URL");
    }
}
