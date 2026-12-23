package com.ridei.sessions.infrastructure.adapter.out.persistence;

import org.springframework.stereotype.Component;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

/**
 * Els adaptadors JDBC escriuen a taules amb FK a {@code riding_session}: abans s'ha de buidar el
 * que JPA encara no ha enviat de la mateixa transacció.
 */
@Component
class JpaFlush {

    @PersistenceContext
    private EntityManager entityManager;

    void flush() {
        if (entityManager.isJoinedToTransaction()) entityManager.flush();
    }
}
