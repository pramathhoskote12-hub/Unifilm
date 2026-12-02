package com.unifilm;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.*;

class DatabaseUrlSupportTests {

    @Test
    void parsesRenderConnectionString() {
        var parsed = DatabaseUrlSupport.parse("postgresql://unifilm:s3cr3t@dpg-abc123-a:5432/unifilm");
        assertNotNull(parsed);
        assertEquals("jdbc:postgresql://dpg-abc123-a:5432/unifilm", parsed.jdbcUrl());
        assertEquals("unifilm", parsed.username());
        assertEquals("s3cr3t", parsed.password());
    }

    @Test
    void parsesPostgresSchemeWithoutPortAndPreservesQueryAndSpecialChars() {
        var parsed = DatabaseUrlSupport.parse("postgres://club_user:p%40ss%2B1@db.example.com/unifilm?sslmode=require");
        assertNotNull(parsed);
        assertEquals("jdbc:postgresql://db.example.com/unifilm?sslmode=require", parsed.jdbcUrl());
        assertEquals("club_user", parsed.username());
        assertEquals("p@ss+1", parsed.password());
    }

    @Test
    void leavesJdbcUrlUntouched() {
        assertNull(DatabaseUrlSupport.parse("jdbc:postgresql://localhost:5432/postgres"));
    }

    @Test
    void appliesDatabaseUrlAndRespectsExplicitCredentials() {
        MockEnvironment env = new MockEnvironment()
                .withProperty("DATABASE_URL", "postgresql://render_user:render_pass@dpg-host:5432/unifilm");

        DatabaseUrlSupport.apply(env);

        assertEquals("jdbc:postgresql://dpg-host:5432/unifilm", env.getProperty("spring.datasource.url"));
        assertEquals("render_user", env.getProperty("spring.datasource.username"));
        assertEquals("render_pass", env.getProperty("spring.datasource.password"));

        MockEnvironment explicit = new MockEnvironment()
                .withProperty("DB_URL", "postgres://ignored:ignored@host:5432/db")
                .withProperty("DB_USERNAME", "custom_user")
                .withProperty("DB_PASSWORD", "custom_pass");

        DatabaseUrlSupport.apply(explicit);

        assertEquals("jdbc:postgresql://host:5432/db", explicit.getProperty("spring.datasource.url"));
        assertNull(explicit.getProperty("spring.datasource.username"));
        assertNull(explicit.getProperty("spring.datasource.password"));
    }
}
