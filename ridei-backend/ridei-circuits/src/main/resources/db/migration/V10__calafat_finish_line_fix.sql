-- Línea de meta de Calafat (trazado Principal): se alarga por la derecha.
--
-- La puerta de V8 (10 m a la izquierda y 6,5 m a la derecha del eje de OSM) no cubre la pista
-- real. Medido con la telemetría de dos tandas del 2026-11-27 (1 Hz, precisión GPS ~2 m),
-- contando desde el extremo izquierdo de la puerta:
--   - los 15 pasos por la recta caen entre 11,5 y 27,6 m (la puerta acababa en 16,4 m, así que
--     solo contaban algunos y las demás vueltas se juntaban: 403 s / 12,2 km en una);
--   - las entradas a boxes pasan a 47,7 m.
-- El eje de OSM está unos 10 m a la izquierda de por donde se rueda, y el pit lane bastante
-- más lejos de lo que daba OSM (12,9 m).
--
-- Se mantiene el punto izquierdo y la dirección de la puerta; el derecho pasa a 36 m del
-- izquierdo: 8 m de margen sobre el paso más a la derecha y casi 12 m antes del pit lane. Con
-- esta puerta (y los 15 m que el crono añade por la izquierda) cuentan los 15 pasos y ninguna
-- entrada a boxes.
--
-- Las sesiones guardadas conservan la meta antigua en su snapshot hasta
-- POST /api/v1/sessions/{id}/recalculate.

UPDATE layout SET
    finish_line = ST_GeomFromText('LINESTRING(
        0.839336 40.932277, 0.839654 40.932060)', 4326)
WHERE id = '30000000-0000-4000-8000-000000000006';
