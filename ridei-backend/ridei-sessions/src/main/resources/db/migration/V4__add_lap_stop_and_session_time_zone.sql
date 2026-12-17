-- velocitat-maxima v0.3.
-- has_stop: la vuelta tiene una parada (< 10 km/h durante 5 s o más, R24). NULL en las vueltas
--   cuyo rango se calculó antes de esta migración (cuentan como sin parada hasta recalcular la
--   sesión) y en las que aún no tienen rango.
-- time_zone: zona horaria (tzdb) del móvil al empezar a grabar, para agrupar por día de rodada
--   (R16). NULL en las sesiones subidas sin zona o con una zona no válida.
-- Sin valor por defecto: las filas existentes quedan a NULL (R25, sin recálculo masivo).
ALTER TABLE session_lap
    ADD COLUMN has_stop BOOLEAN;

ALTER TABLE riding_session
    ADD COLUMN time_zone VARCHAR(64);
