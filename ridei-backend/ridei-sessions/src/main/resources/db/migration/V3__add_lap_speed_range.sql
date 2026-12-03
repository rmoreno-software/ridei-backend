-- Velocidad mínima y máxima (km/h) de cada vuelta, calculadas al cronometrar con los mismos
-- puntos que la traza. Nulas en las vueltas cronometradas antes de esta migración: se rellenan
-- al recalcular la sesión (POST /sessions/{id}/recalculate).
ALTER TABLE session_lap
    ADD COLUMN min_speed_kmh DOUBLE PRECISION,
    ADD COLUMN max_speed_kmh DOUBLE PRECISION;
