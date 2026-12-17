package com.ridei.sessions.application;

import com.ridei.sessions.domain.model.Session;

/**
 * Detalle de una sesión (pantalla 05). El listado sigue con {@link SessionSummary}: no necesita
 * {@code hasStoredSamples} y así no consulta la telemetría de cada sesión.
 *
 * @param personalBest     la mejor vuelta de la sesión es el récord del piloto con esa moto en ese trazado
 * @param hasStoredSamples tiene muestras guardadas: se puede recalcular y pedir sus trazas (R27)
 */
public record SessionDetail(Session session, boolean personalBest, boolean hasStoredSamples) {}
