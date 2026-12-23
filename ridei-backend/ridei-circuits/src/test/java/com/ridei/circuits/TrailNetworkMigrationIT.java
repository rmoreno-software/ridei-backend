package com.ridei.circuits;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.Map;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * Migració de dades de V11 (C§1.15, END-15) sobre un catàleg migrat fins a V10: una base de dades
 * pròpia al mateix contenidor, perquè la compartida ja està a l'última versió.
 */
class TrailNetworkMigrationIT {

    private static final UUID VENUE = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    private static final UUID ENDURO_WITHOUT_LAYOUTS = UUID.fromString("a1000000-0000-4000-8000-000000000001");
    private static final UUID ENDURO_WITH_LAYOUT = UUID.fromString("a1000000-0000-4000-8000-000000000002");
    private static final UUID ENDURO_ONLY_MERGED_LAYOUT = UUID.fromString("a1000000-0000-4000-8000-000000000003");
    private static final UUID TRIAL = UUID.fromString("a1000000-0000-4000-8000-000000000004");
    private static final UUID MOTOCROSS = UUID.fromString("a1000000-0000-4000-8000-000000000005");

    @Test
    @DisplayName("END-15 — en desplegar, les pistes ENDURO sense traçats actius passen a TRAIL_NETWORK i la resta queden circuit tancat")
    void migratesExistingTracks() throws Exception {
        String database = "migration_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection admin = DriverManager.getConnection(
                PostgisIntegrationTest.POSTGIS.getJdbcUrl(), PostgisIntegrationTest.POSTGIS.getUsername(), PostgisIntegrationTest.POSTGIS.getPassword());
             Statement statement = admin.createStatement()) {
            statement.execute("CREATE DATABASE " + database);
        }
        String url = PostgisIntegrationTest.POSTGIS.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
            url, PostgisIntegrationTest.POSTGIS.getUsername(), PostgisIntegrationTest.POSTGIS.getPassword());

        flyway(dataSource, "10").migrate();
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.update("""
            INSERT INTO venue (id, name, normalized_name, country_code, latitude, longitude, status, created_at, updated_at)
            VALUES (?, 'Migració', 'migracio', 'ES', -40.0, -30.0, 'VERIFIED', now(), now())""", VENUE);
        insertTrack(jdbc, ENDURO_WITHOUT_LAYOUTS, "ENDURO", "Corriols");
        insertTrack(jdbc, ENDURO_WITH_LAYOUT, "ENDURO", "Bucle");
        insertTrack(jdbc, ENDURO_ONLY_MERGED_LAYOUT, "ENDURO", "Antic");
        insertTrack(jdbc, TRIAL, "TRIAL", "Trial");
        insertTrack(jdbc, MOTOCROSS, "MOTOCROSS", "MX");
        UUID kept = UUID.randomUUID();
        insertLayout(jdbc, kept, ENDURO_WITH_LAYOUT, "Bucle", true, "VERIFIED", null);
        UUID canonical = UUID.randomUUID();
        insertLayout(jdbc, canonical, ENDURO_WITH_LAYOUT, "Bucle curt", false, "VERIFIED", null);
        insertLayout(jdbc, UUID.randomUUID(), ENDURO_ONLY_MERGED_LAYOUT, "Antic", false, "MERGED", canonical);

        flyway(dataSource, "11").migrate();

        Map<UUID, String> types = new java.util.HashMap<>();
        jdbc.query("SELECT id, type FROM track WHERE venue_id = ?",
            rs -> { types.put(rs.getObject("id", UUID.class), rs.getString("type")); }, VENUE);
        assertThat(types).containsEntry(ENDURO_WITHOUT_LAYOUTS, "TRAIL_NETWORK")
            .containsEntry(ENDURO_ONLY_MERGED_LAYOUT, "TRAIL_NETWORK")
            .containsEntry(ENDURO_WITH_LAYOUT, "CLOSED_CIRCUIT")
            .containsEntry(TRIAL, "CLOSED_CIRCUIT")
            .containsEntry(MOTOCROSS, "CLOSED_CIRCUIT");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM venue WHERE perimeter IS NOT NULL", Long.class)).isZero();
    }

    private static Flyway flyway(DriverManagerDataSource dataSource, String target) {
        return Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").target(target).load();
    }

    private static void insertTrack(JdbcTemplate jdbc, UUID id, String discipline, String name) {
        jdbc.update("""
            INSERT INTO track (id, venue_id, discipline, name, normalized_name, status, created_at)
            VALUES (?, ?, ?, ?, ?, 'VERIFIED', now())""", id, VENUE, discipline, name, name.toLowerCase());
    }

    private static void insertLayout(JdbcTemplate jdbc, UUID id, UUID track, String name, boolean isDefault, String status, UUID mergedInto) {
        jdbc.update("""
            INSERT INTO layout (id, track_id, name, normalized_name, is_default, status, merged_into_id, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, now())""", id, track, name, name.toLowerCase(), isDefault, status, mergedInto);
    }
}
