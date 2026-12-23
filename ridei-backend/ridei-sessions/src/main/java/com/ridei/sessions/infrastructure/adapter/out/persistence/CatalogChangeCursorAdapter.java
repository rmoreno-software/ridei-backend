package com.ridei.sessions.infrastructure.adapter.out.persistence;

import java.util.Map;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.ridei.sessions.domain.port.out.CatalogChangeCursorPort;

/**
 * Taula {@code catalog_change_cursor} (una fila, creada per V5). {@code FOR UPDATE}: si mai hi ha
 * dues instàncies, la segona espera el lot de la primera en lloc de repetir-lo.
 */
@Component
class CatalogChangeCursorAdapter implements CatalogChangeCursorPort {

    private final NamedParameterJdbcTemplate jdbc;

    CatalogChangeCursorAdapter(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public long lastSeq() {
        Long value = jdbc.queryForObject("SELECT last_seq FROM catalog_change_cursor WHERE id = 1 FOR UPDATE", Map.of(), Long.class);
        return value == null ? 0 : value;
    }

    @Override
    public void save(long lastSeq) {
        jdbc.update("UPDATE catalog_change_cursor SET last_seq = :seq WHERE id = 1", Map.of("seq", lastSeq));
    }
}
