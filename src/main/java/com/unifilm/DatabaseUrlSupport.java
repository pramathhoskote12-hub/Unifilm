package com.unifilm;

import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Normalizes Render/Heroku/Railway style {@code postgres://} or {@code postgresql://}
 * URLs (from {@code DB_URL} or {@code DATABASE_URL}) into Spring's JDBC datasource properties.
 */
final class DatabaseUrlSupport {

    record ParsedDatabaseUrl(String jdbcUrl, String username, String password) {}

    private DatabaseUrlSupport() {}

    static void apply(ConfigurableEnvironment env) {
        String rawUrl = firstNonBlank(env.getProperty("DB_URL"), env.getProperty("DATABASE_URL"));
        ParsedDatabaseUrl parsed = parse(rawUrl);
        if (parsed == null) return;

        Map<String, Object> overrides = new LinkedHashMap<>();
        overrides.put("spring.datasource.url", parsed.jdbcUrl());
        if (parsed.username() != null && isBlank(env.getProperty("DB_USERNAME"))) {
            overrides.put("spring.datasource.username", parsed.username());
        }
        if (parsed.password() != null && isBlank(env.getProperty("DB_PASSWORD"))) {
            overrides.put("spring.datasource.password", parsed.password());
        }
        env.getPropertySources().addFirst(new MapPropertySource("databaseUrlOverrides", overrides));
    }

    static ParsedDatabaseUrl parse(String rawUrl) {
        if (isBlank(rawUrl)) return null;
        String trimmed = rawUrl.trim();
        if (!trimmed.startsWith("postgres://") && !trimmed.startsWith("postgresql://")) {
            return null;
        }

        URI uri = URI.create(trimmed);
        String host = uri.getHost();
        if (isBlank(host)) {
            throw new IllegalArgumentException("Database URL is missing a host.");
        }

        StringBuilder jdbc = new StringBuilder("jdbc:postgresql://").append(host);
        if (uri.getPort() != -1) {
            jdbc.append(':').append(uri.getPort());
        }
        String path = uri.getRawPath();
        jdbc.append(isBlank(path) ? "/" : path);
        if (!isBlank(uri.getRawQuery())) {
            jdbc.append('?').append(uri.getRawQuery());
        }

        String username = null;
        String password = null;
        String userInfo = uri.getRawUserInfo();
        if (!isBlank(userInfo)) {
            int colon = userInfo.indexOf(':');
            if (colon >= 0) {
                username = decodePercent(userInfo.substring(0, colon));
                password = decodePercent(userInfo.substring(colon + 1));
            } else {
                username = decodePercent(userInfo);
            }
        }

        return new ParsedDatabaseUrl(jdbc.toString(), username, password);
    }

    private static String decodePercent(String value) {
        return URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8);
    }

    private static String firstNonBlank(String first, String second) {
        return !isBlank(first) ? first : second;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
