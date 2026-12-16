package com.hafiz.disputeresolver.support;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.platform.commons.support.AnnotationSupport;
import org.springframework.boot.test.context.SpringBootTest;

// Refuses to run any Spring test unless DB_URL names a dedicated test database.
//
// Spring tests start the app, so Liquibase migrates whatever database they connect to, and
// many test classes delete rows as fixture setup. Without DB_URL the app falls back to the
// normal `disputes` database, and DB_URL could point at the demo database - so a stray
// `./mvnw test` could rewrite or delete real local data.
//
// Registered globally (META-INF/services + junit-platform.properties), so it runs before
// any class-level extension: before the Spring context, Liquibase or any fixture touches
// a database. Tests that don't start Spring (plain unit tests) are unaffected.
public class TestDatabaseGuard implements BeforeAllCallback {

    static final String REQUIRED_SUFFIX = "_test";

    // jdbc:postgresql://host[:port]/database[?params]
    private static final Pattern POSTGRES_URL = Pattern.compile("^jdbc:postgresql://[^/]+/([^/?]+)(\\?.*)?$");

    @Override
    public void beforeAll(ExtensionContext context) {
        if (!AnnotationSupport.isAnnotated(context.getTestClass(), SpringBootTest.class)) {
            return;
        }
        requireTestDatabase(configuredUrl());
    }

    // Same lookup order Spring uses for ${DB_URL}: system property, then environment.
    private static String configuredUrl() {
        return Optional.ofNullable(System.getProperty("DB_URL")).orElseGet(() -> System.getenv("DB_URL"));
    }

    static void requireTestDatabase(String url) {
        if (url == null || url.isBlank()) {
            throw refuse("DB_URL is not set, so tests would fall back to the normal `disputes` database.");
        }
        Matcher matcher = POSTGRES_URL.matcher(url.trim());
        if (!matcher.matches()) {
            throw refuse("DB_URL is not a PostgreSQL JDBC URL with a database name: " + url);
        }
        String database = matcher.group(1);
        if (!database.endsWith(REQUIRED_SUFFIX)) {
            throw refuse("DB_URL points at `" + database + "`, which is not a dedicated test database (its name"
                    + " must end in `" + REQUIRED_SUFFIX + "`).");
        }
    }

    private static IllegalStateException refuse(String reason) {
        return new IllegalStateException("Refusing to run database tests: " + reason
                + " Nothing has been changed. Point DB_URL at a dedicated test database, e.g."
                + " DB_URL=jdbc:postgresql://localhost:5432/dispute_resolver_test (see README, \"Databases\").");
    }
}
