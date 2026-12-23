# Sessions (`ridei-sessions`)

Registro de tandas en circuito y análisis para mejorar como piloto. Es el backend de las pantallas
02, 04–09, 11, 12, 14–16 y 22–22E del diseño *Ridei: Coach de circuito móvil*: historial, resumen de
sesión, vuelta ideal, gráfico velocidad–distancia, ficha de curva, ranking de tiempo perdido,
visor de trazada, récords, la vuelta de referencia del HUD y los tiempos manuales de antes de
Ridei (§6).

| | |
|---|---|
| Módulo / paquete | `ridei-sessions` / `com.ridei.sessions` |
| Puerto | `8084` |
| Base de datos | `ridei_sessions` en `ridei-postgres` (Postgres 16, sin PostGIS) |
| Depende de | `ridei-circuits` (catálogo, meta, dibujo, perímetro, paddock, áreas y puerta) y `ridei-garage` (la moto es tuya) con el token del piloto al **subir**, **recalcular**, **asociar**, **apuntar** tiempos manuales e **importar** notas; `ridei-circuits` con el **token de servicio** de identity en segundo plano (cola de procesamiento y registro de cambios del catálogo, §7) |

## 1. Flujo

```
App (logger GPS/IMU)                 ridei-sessions                       circuits / garage
──────────────────                   ──────────────                       ─────────────────
elige trazado (circuits) y moto
genera sessionId (UUID) al grabar
graba muestras {t, lat, lon, speed…}
PUT /api/v1/sessions/{sessionId} ──▶ ¿ya existe? → 200 (idempotente)
                                     garage: GET /motorbikes ─────────▶ (token del piloto)
                                     circuits: GET /venues/{venueId} ─▶ (token del piloto)
                                     congela meta + dibujo del trazado
                                     cronometra vueltas y sectores
                                     guarda sesión + telemetría
                     ◀── 201 resumen con vueltas
GET …/{id}, /ideal-lap, /corners…    todo se calcula desde lo guardado (no llama a nadie)
```

- **Idempotencia**: el `sessionId` lo genera la app al empezar a grabar. Si la subida falla
  (cobertura en el paddock), se reintenta con el mismo id sin duplicar. Otro piloto con el mismo
  id → `409`.
- **Snapshot**: la meta y el dibujo del trazado se copian en la sesión. **Cambia con
  sesiones-enduro (I4):** si un trazado recibe meta o dibujo nuevos, o cambia la puerta, el
  perímetro, el paddock o un área del recinto, las sesiones afectadas se **reprocesan solas** a
  partir del registro de cambios del catálogo (§7.4). `POST …/recalculate` sigue existiendo; si
  el trazado o la pista se han fusionado, sigue la fusión como el paso 0 de la subida
  (`CatalogAssociationStep`). Un trazado borrado sin fusión sigue dando el `422` de VEL-28.
- **Token del piloto**: en las peticiones del piloto, sessions llama a circuits y garage reenviando
  el `Authorization` de la petición. Así garage decide qué motos son tuyas y circuits aplica su
  revocación online.
- **Token de servicio** (sesiones-enduro, D1): lo que corre en segundo plano (cola, registro de
  cambios, tareas de arranque) pide a identity un token `SERVICE` a cambio de una aserción firmada
  con la clave ES256 propia de sessions (`sessions.service-auth.private-key`). No es un secreto
  compartido: identity solo tiene la clave pública.

## 2. Dominio

```
Session (agregado)
├── RiderId (del JWT)                 ├── LayoutSnapshot: venue, track, layout + TrackGeometry
├── MotorbikeSnapshot (garage)        ├── Conditions (temperatura, DRY/DAMP/WET), notas
└── LapTiming: Lap[] (tiempo, sectores, distancia, LapValidity), reversedDirection
Telemetry (aparte; grande): TelemetrySample[] — t, posición, velocidad, precisión, inclinación
```

Servicios de dominio (Java puro, sin Spring):

| Clase | Qué hace |
|---|---|
| `LapTimer` → `TimedRun` | Crono GPS: pasos por meta y puertas de sector, vueltas, validez; trazas por distancia y vuelta ideal cosida |
| `CornerAnalyzer` | Detecta curvas en la mejor vuelta y mide cada paso por ellas |
| `PersonalRecords` | Récord por (trazado, moto): mejor vuelta GPS, ideal histórica, mejor tiempo manual, evolución |
| `ManualTimeNotesParser` | Notas pegadas → circuito, fecha, tiempo(s), condiciones (§6.2) |
| `CatalogMatcher` | Dentro de un complejo, elige pista y trazado según el texto (§6.2) |

### 2.1 Cronometraje (`LapTimer`)

Pensado para el GPS de un móvil (1 Hz habitual, unos metros de error) y para loggers de 10–25 Hz:

- **Cruce interpolado**: el instante del paso por meta se interpola dentro del tramo entre dos
  fixes (a 1 Hz y 150 km/h hay ~40 m entre fixes). Error en tests: < 0,25 s a 1 Hz con ±3 m de
  ruido, < 0,05 s a 10 Hz.
- **Meta alargada 15 m por la izquierda**. La meta del catálogo acaba en el muro de boxes; por la
  derecha no se alarga para que pasar por el pit lane **no** cuente como vuelta.
- **Sentido**: solo cuentan los cruces en el sentido de la marcha. Si la mayoría van al revés
  que el catálogo, se cronometra al revés y la sesión sale con `reversedDirection = true`. Lo he
  hecho así porque el sentido de Calafat es inferido (ver [database.md](database.md) §3): si fuera
  al revés, verías tus vueltas igualmente, y el flag indicaría que el sentido del catálogo está mal.
- **Vuelta de salida y de entrada**: lo que va antes del primer paso por meta y después del último
  no son vueltas.
- **Validez** (`LapValidity`), según el recorrido frente a la longitud del trazado:
  `TOO_SHORT` < 85 % (atajo), `TOO_LONG` > 115 % (meta no detectada: dos vueltas en una, o paso por
  boxes), `GPS_GAP` (hueco > 5 s entre fixes) y `VALID`. Solo las válidas cuentan para la mejor
  vuelta, la ideal, las curvas y los récords.
- **Distancia recorrida**: se integra la velocidad GPS (Doppler) si viene en las muestras. Sumar
  distancias entre posiciones con ruido infla el recorrido, y a 10 Hz invalidaba todas las vueltas.
  **La app debe enviar `speed`.**
- **Sectores**: el catálogo aún no define sectores. Se usan **4 sectores de igual longitud** del
  dibujo (`TrackGeometry.DEFAULT_SECTOR_COUNT`), con puertas perpendiculares de 40 m. Así los
  límites son estables entre sesiones, que es lo que necesita la ideal histórica. Una puerta solo
  cuenta cerca de donde le toca (±15 % de la vuelta), para que las horquillas de Calafat no
  confundan. Si no se detecta una puerta, ese sector queda `null` y la vuelta no entra en la ideal.
- **Fixes** con `accuracy` > 25 m se descartan. Los que no declaran precisión, o la declaran
  negativa o no finita (`-1` de iOS sin señal), se conservan sin precisión (desde la v0.3 de
  velocidad máxima; antes se descartaban).

### 2.2 Trazas por distancia

`TimedRun.trace(n)` devuelve la vuelta indexada por **distancia sobre el trazado** (0 → longitud).
Se normaliza por tramos, anclada en la meta y en cada puerta de sector, así dos vueltas con
líneas distintas se comparan punto a punto. De ahí salen el visor (15/16), el gráfico con delta
acumulado (07) y la **vuelta ideal cosida** (06): cada sector sale de la vuelta en la que se hizo,
desplazado en el tiempo.

### 2.3 Curvas (`CornerAnalyzer`)

- **Curva**: un mínimo de velocidad de la mejor vuelta, con al menos 15 km/h de frenada antes y
  10 km/h de aceleración después. Se fusionan mínimos a menos de 80 m. Se numeran T1, T2… desde la
  meta, y el sentido (izq./der.) sale de la geometría.
- **Zona de cada curva**: del punto de frenada (máxima velocidad antes del vértice) al de la
  siguiente. Las zonas cubren la vuelta entera, así la suma de pérdidas es lo recuperable por curvas.
- **Paso** (por vuelta válida): tiempo en la zona, velocidad de entrada, mínima y de salida
  (80 m después del vértice), metros de frenada antes del vértice e inclinación máxima.
- **Pérdida**: el tiempo de la mejor vuelta en la zona menos el mejor paso de la sesión.
- **Causa** de la mejor vuelta frente al mejor paso:
  - `BRAKING`: frena > 10 m antes.
  - `MIN_SPEED`: el vértice es > 3 km/h más lento.
  - `EXIT`: la salida es > 3 km/h más lenta.
  - `LINE`: nada de lo anterior, con lo que el tiempo se pierde en la línea.
  - `NONE`: la mejor vuelta ya hace su mejor paso.

A 1 Hz hay un punto cada ~40 m, así que los mínimos y los puntos de frenada son aproximados. La
ficha de curva es fiable con 10 Hz o más.

### 2.4 Velocidad: picos y paradas (`SpeedProfile`)

Rango de velocidad (mínima y máxima) de cada vuelta, de la sesión y del récord. Todo el cálculo
está en `SpeedProfile`, que construye `LapTimer.Track`. No cambia el cronometraje (pasos por meta,
distancia ni validez).

- **Velocidad bruta** de cada muestra: la Doppler × 3,6 si viene; si no, la que sale de las
  posiciones (camino `i-1 → i → i+1` entre su tiempo). Es la que usan la comparación y las curvas.
- **Picos** (solo en muestras **sin** Doppler; una velocidad Doppler siempre cuenta):
  - *Alto*: la ventana de la muestra toca un salto de ida y vuelta (desviación
    `d(j-1,j) + d(j,j+1) − d(j-1,j+1)` ≥ 5 m **y** ≥ 15 m/s, por segundo de ventana), que marca
    `j-1`, `j` y `j+1`, o un tramo de más de 120 m/s, que marca sus dos muestras.
  - *Bajo*: una muestra por debajo de 10 km/h dentro de una tirada lenta de menos de 5 s (el GPS
    congelado que luego recupera la posición).
- **Tiradas lentas y paradas**: sobre toda la grabación, saltándose los picos altos, las muestras
  seguidas por debajo de 10 km/h (con 0,001 de tolerancia por el `float` del `TelemetryCodec`).
  Una tirada de **5 s o más** (de la primera a la última muestra) es una **parada**. Una vuelta
  tiene parada si el intervalo de la parada se cruza con el suyo, también si la parada cruza la
  meta.
- **Velocidad plausible**: la bruta, salvo en los picos, que no tienen. En un paso por meta o por
  puerta se interpola entre las dos muestras; si una es pico se usa la de la otra, y si lo son las
  dos el paso queda sin velocidad.
- **Rango de vuelta** (`Lap.speed`): de la velocidad plausible de los puntos de su traza (pasos por
  puerta y muestras de dentro), redondeada a 0,1 km/h. Lo tienen también las vueltas no válidas y
  las que tienen parada. `Lap.hasStop`: `true`/`false`; `null` si el rango se calculó antes de la
  v0.3 (cuenta como sin parada).
- **Rango de sesión** (y del récord): solo de las vueltas **válidas y sin parada**.
- **Rellenar sesiones antiguas** (`LapSpeedBackfill`, al arrancar): solo las vueltas sin rango y
  **sin volver a cronometrar**. El rango sale de las muestras entre el inicio y el final guardados
  y de la velocidad en esos dos instantes, interpolada por tiempo. Las vueltas que ya tienen rango
  (también las de antes de la v0.3) no se tocan hasta que el piloto recalcula.

## 3. API

Todas las rutas requieren `Authorization: Bearer <access token>`. El piloto sale siempre del
token. Una sesión de otro piloto responde `404`, igual que una que no existe. Los tiempos van en
**milisegundos** y las distancias en metros.

| Método y ruta | Pantalla | Respuesta |
|---|---|---|
| `PUT /api/v1/sessions/{sessionId}` | subir al acabar la tanda | `201` nueva y procesada · `202` nueva, se procesa en segundo plano (`PENDING`) · `200` ya existía |
| `GET /api/v1/sessions?motorbikeId=&layoutId=&trackId=&categoryGroup=` | 02 historial | lista, más reciente primero; cada sesión con `layoutPath` y `finishLine` de su snapshot (miniatura del trazado; vacío y `null` sin trazado) |
| `GET /api/v1/sessions/{id}` | 05 resumen + vueltas | detalle |
| `PATCH /api/v1/sessions/{id}` | renombrar, condiciones, notas | detalle |
| `DELETE /api/v1/sessions/{id}` | | `204` |
| `POST /api/v1/sessions/{id}/recalculate` | 03 tras corregir la meta | detalle |
| `GET /api/v1/sessions/{id}/ideal-lap` | 06 vuelta ideal | sectores y de qué vuelta sale cada uno |
| `GET /api/v1/sessions/{id}/ideal-lap/trace` | 06/07 | traza de la ideal |
| `GET /api/v1/sessions/{id}/laps/{n}/trace` | 15/16 visor | posición, velocidad e inclinación por distancia |
| `GET /api/v1/sessions/{id}/laps/{n}/comparison?compareTo=ideal\|best\|{n}` | 07 gráfico + delta | |
| `GET /api/v1/sessions/{id}/corners` | 08 ficha de curva · 09 ranking | |
| `GET /api/v1/sessions/records?layoutId=&motorbikeId=` | 11 mejor por circuito · 14 ficha de trazado | |
| `GET /api/v1/sessions/reference-lap?layoutId=&motorbikeId=` | 04 HUD (delta en vivo) | `200` · `204` si aún no hay récord |
| `…/manual-times…` | 22–22E tiempos manuales | ver §6.1 |
| `POST /api/v1/sessions/{id}/gate-proposal/confirm` · `…/discard` | resumen de red | detalle (§7.5) |
| `POST /api/v1/sessions/{id}/gate-marks/preview` · `…/gate-marks` | "Marcar puerta aquí" | vista previa · detalle (§7.5) |
| `PUT /api/v1/sessions/{id}/association` | asociar, elegir o corregir recinto, pista o trazado | detalle (§7.3) |
| `GET /api/v1/sessions/engine-hours?motorbikeId=` | garaje | horas de motor por moto (§7.6) |
| `GET /api/v1/sessions/notices` · `POST …/notices/{id}/ack` | avisos en la app | no leídos · `204` (§7.7) |
| `…/sessions/admin/…` | administración (`ADMIN`) | cola de revisión, avisos de girar la puerta, impacto (§7.8) |

### 3.1 Subir una sesión

```http
PUT /api/v1/sessions/7b0c2f3e-5d1a-4c55-9a0e-2f8d1e6b9c41
Content-Type: application/json

{
  "venueId":  "10000000-0000-4000-8000-000000000009",
  "layoutId": "30000000-0000-4000-8000-000000000006",
  "motorbikeId": "<id de la moto en garage>",
  "name": "Tanda tarde",
  "conditions": { "temperatureCelsius": 24, "trackCondition": "DRY" },
  "notes": null,
  "timeZone": "Europe/Madrid",
  "samples": [
    { "t": 1795521600000, "lat": 40.9322170, "lon": 0.8394240, "speed": 41.2, "accuracy": 3.5, "lean": -12.0 },
    …
  ]
}
```

| Campo de muestra | | |
|---|---|---|
| `t` | obligatorio | instante **del fix GPS** (epoch ms), no el reloj del sistema |
| `lat`, `lon` | obligatorio | grados |
| `speed` | muy recomendado | m/s (velocidad GPS/Doppler) |
| `accuracy` | recomendado | precisión horizontal en metros |
| `lean` | opcional | inclinación en grados, + derecha / − izquierda (IMU) |

Entre 10 y 250 000 muestras por sesión. Desde sesiones-enduro, una grabación de más de 6 h ya no
se rechaza: se parte en continuaciones (§7.2). No importa el orden: se ordenan y se
quitan los duplicados. El backend tolera lo que los móviles marcan como no válido: una velocidad
negativa (`-1` en iOS) o fuera de rango se ignora, igual que una inclinación fuera de rango, y una
`accuracy` negativa o no finita cuenta como desconocida (se conserva el fix). Un fix sin `t`, `lat`
o `lon`, o en `(0, 0)`, se descarta. Ninguno de estos casos rechaza la sesión. `timeZone` es la zona
horaria (tzdb, p. ej. `Europe/Madrid`) del móvil al empezar a grabar, para el día de rodada. Es
opcional: si falta, está vacía, pasa de 64 caracteres o no es una zona de la tzdb, la sesión se
guarda sin zona. Calafat es `venueId 10000000-…-0009`, `layoutId 30000000-…-0006`
(Principal). El trazado *Corto* no tiene meta ni dibujo: desde sesiones-enduro la sesión se acepta
sin vueltas (`layout.timeable: false`, R86). `venueId` y `layoutId` son opcionales, y hay campos
nuevos (`trackId`, `fixedLevel`, `continuesSessionId`, `altitudeSource`, `pauses`, `alt`,
`altAccuracy`, `baroAlt`): ver §7.2. La respuesta lleva también los campos de §7.1.

Respuesta (detalle de sesión, también en `GET /{id}`):

```json
{
  "id": "…", "name": "Tanda tarde", "startedAt": "…", "endedAt": "…",
  "timeZone": "Europe/Madrid", "hasStoredSamples": true,
  "venue": { "id": "…", "name": "Circuit de Calafat" }, "trackName": "Velocidad",
  "layout": { "id": "…", "name": "Principal", "lengthMeters": 3240, "sectorCount": 4, "reversedDirection": false },
  "motorbike": { "id": "…", "name": "Yamaha R6", "category": "…", "categoryGroup": "ASPHALT" },
  "conditions": { "temperatureCelsius": 24, "trackCondition": "DRY" }, "notes": null,
  "personalBest": true,
  "bestLap": { "number": 8, "timeMillis": 102318 },
  "idealLap": { "timeMillis": 101633, "gainMillis": 685 },
  "lapCount": 18, "validLapCount": 17,
  "speed": { "minKmh": 61.2, "maxKmh": 238.4 },
  "laps": [
    { "number": 8, "startedAt": "…", "timeMillis": 102318,
      "sectorsMillis": [24110, 31880, 27450, 18878], "bestSectors": [false, false, true, true],
      "distanceMeters": 3236, "validity": "VALID", "best": true, "deltaToBestMillis": 0,
      "speed": { "minKmh": 63.0, "maxKmh": 236.9 }, "hasStop": false }
  ]
}
```

`speed` (km/h) de cada vuelta se calcula al cronometrar con los mismos puntos que su traza (`minSpeedKmh`/`maxSpeedKmh` de `/laps/{n}/trace`), sin los picos de GPS (§2.4). El de la sesión es la mínima y la máxima **solo de las vueltas válidas y sin parada** (`hasStop`; una vuelta con paso por boxes bajaría la mínima casi a cero). El de la vuelta es `null` solo en vueltas cronometradas antes de la migración V3 que aún no se han podido rellenar (se rellenan al arrancar el servicio, §2.4); el de la sesión, también si ninguna vuelta válida sin parada tiene rango. `hasStop` es `null` si el rango se calculó antes de la v0.3. `hasStoredSamples` dice si se puede recalcular y pedir las trazas. `timeZone` es `null` si la sesión se subió sin zona. La lista (`GET /sessions`) también lleva el `speed` y el `timeZone` de cada sesión.

### 3.2 Resto de respuestas (resumen)

- **`/ideal-lap`**: `{timeMillis, bestLapNumber, bestLapMillis, gainMillis, sectors:[{index, fromMeters, toMeters, timeMillis, fromLap, gainVsBestLapMillis}]}`.
- **`/laps/{n}/trace`** y **`/ideal-lap/trace`**: `{lap, timeMillis, lengthMeters, minSpeedKmh, maxSpeedKmh, points:[{d, t, v, lat, lon, lean}]}`. `d` es la distancia en m, `t` los ms desde la meta y `v` los km/h. `lap = 0` es la ideal. `v` es `null` en un punto que es un pico de GPS (§2.4), y `minSpeedKmh`/`maxSpeedKmh` salen de los `v` no nulos (`null` si no hay ninguno).
- **`/laps/{n}/comparison`**: `{lap, lapTimeMillis, referenceLap, referenceTimeMillis, finalDeltaMillis, lengthMeters, points:[{d, v, refV, delta}]}`. Un `delta` positivo es que vas por detrás.
- **`/corners`**: `{referenceLap, totalRecoverableMillis, ranking:[4, 7, …], corners:[{number, label:"T4", direction, apexDistanceMeters, apex, zoneStartMeters, zoneEndMeters, bestPassLap, bestLapLossMillis, averageLossMillis, cause, bestLapPass, bestPass, passes:[{lap, timeMillis, entrySpeedKmh, minSpeedKmh, exitSpeedKmh, brakingMetersBeforeApex, maxLeanDegrees}]}]}`.
- **`/records`**: `[{venueId, venueName, layoutId, layoutName, motorbike, bestLap:{sessionId, lap, timeMillis, date}, idealLap:{timeMillis, sectors:[{index, timeMillis, sessionId, lap}]}, bestManual:{manualTimeId, timeMillis, precision, date, source}, sessionCount, validLapCount, manualTimeCount, evolution:[{source, sessionId, manualTimeId, startedAt, date, bestLapMillis, precision}], speed:{minKmh, maxKmh}, maxSpeedReachedAt, firstSessionStartedAt}]`. `speed` es la mínima y la máxima de los rangos de sesión (vueltas válidas sin parada) de todas las sesiones GPS de ese trazado con esa moto, sea cual sea su geometría (`null` si no hay). Para desempatar la velocidad máxima en la app: `maxSpeedReachedAt` es el `startedAt` de la sesión más antigua cuyo rango tiene esa máxima (`null` si y solo si `speed` lo es) y `firstSessionStartedAt` el de la sesión GPS más antigua (`null` si solo hay tiempos manuales). Las vueltas guardadas antes de calcular la velocidad la reciben al arrancar el servicio (`LapSpeedBackfillRunner`), sin volver a cronometrar (§2.4).
  Hay un récord por (trazado, moto) con alguna vuelta GPS válida **o** algún tiempo manual, así que
  `bestLap` e `idealLap` pueden ser `null` (solo manuales) y `bestManual` es `null` si no hay
  manuales. `evolution` mezcla las dos fuentes (`source` `GPS` / `MANUAL`) por fecha; los manuales
  no tienen `startedAt`, solo `date`.
- **`/reference-lap`**: `{sessionId, timeMillis, sectorsMillis, finishLine:[left, right], sectorGates:[[left, right], …], trace}`. Las puertas son las de cronometrar, ya orientadas en el sentido en que se rodó. Con ellas el HUD da los mismos sectores que el servidor.

### 3.3 Errores

| Estado | Cuándo |
|---|---|
| `400` | JSON mal formado, validación, muestras inválidas (< 10 fixes útiles, coordenadas fuera de rango…), `fixedLevel` incoherente con los ids enviados |
| `401` | sin token, o token revocado según circuits o garage |
| `404` | sesión, vuelta o tiempo manual inexistente (o de otro piloto) |
| `409` | `sessionId` o id de tiempo manual usado por otro piloto; modificación concurrente. Dos subidas simultáneas del mismo piloto con el mismo id se resuelven como un reintento (`200`) |
| `422` | moto que no está en tu garaje, sesión sin vueltas válidas (ideal, curvas, comparación). Desde sesiones-enduro, un trazado inexistente o sin meta o dibujo **ya no** da `422` al subir: se reasocia o queda sin vueltas. Los errores nuevos llevan `code` (§7.9). `"Session has no stored samples"`: recalcular o pedir `/laps/{n}/trace` o `/ideal-lap/trace` de una sesión sin muestras guardadas. Se comprueba antes de llamar a circuits; en `/laps/{n}/trace`, después del `404` de la vuelta. La comparación, las curvas y `/reference-lap` sin muestras siguen dando `500` |
| `503` | circuits o garage no responden al subir, recalcular, apuntar o importar. La app debe reintentar la subida más tarde con el mismo id |

## 4. Persistencia

`V1__create_sessions.sql`:

- `riding_session`: snapshot del trazado (`layout_path`, `finish_line` en JSONB) y de la moto.
  También guarda desnormalizados `best_lap_ms`, `ideal_lap_ms` y `valid_lap_count`.
- `session_lap`: `sector_ms BIGINT[]`.
- `manual_lap_time` (`V2`): tiempos manuales, con el trazado y la moto congelados como en
  `riding_session` pero sin geometría. `lap_date DATE`, `lap_precision`, `time_source`,
  `other_laps_ms BIGINT[]`.
- `V3`: `session_lap.min_speed_kmh`/`max_speed_kmh` (rango de cada vuelta).
- `V4`: `session_lap.has_stop BOOLEAN` (nulo = rango de antes de la v0.3 o sin rango) y
  `riding_session.time_zone VARCHAR(64)` (zona tzdb de grabación, nula si no llegó).
- `V5` (sesiones-enduro): `riding_session` gana la asociación (`track_id`, tipo y disciplina,
  `association_status`, `fixed_level`, candidatos, pin sugerido), el procesamiento
  (`timing_model`, `processing_profile`, `processing_state`, métricas, paradas, idas al paddock,
  `outside_venue`, propuesta de puerta, `track_context`, recuadro de la traza), las continuaciones y
  las pausas; los campos del trazado pasan a ser nulables. `session_lap` gana `net_time_ms`,
  `direction`, `outside_perimeter`, `gate_status` y `source`, y `duration_ms` pasa a ser nulable.
  `manual_lap_time` gana `track_id`/`track_type` y el trazado pasa a ser nulable. Tablas nuevas:
  `engine_hours_contribution`, `rider_notice`, `gate_discard`, `gate_crossing`,
  `gate_flip_dismissal`, `catalog_change_cursor`, `processing_job` y `catalog_merge`. Las sesiones
  de antes quedan `ASSOCIATED`, fijadas a `LAYOUT` y con el modelo `LAYOUT` (R89, END-99); su pista
  la rellena `BackfillTrackRefs` al arrancar.
- `session_telemetry`: muestras en binario comprimido (`TelemetryCodec`, `ridei-bin-v1`, unos 21
  bytes por muestra). Una tanda de 30 min a 10 Hz ocupa ~380 KB.

Los ids de otros contextos se guardan sin FK. El análisis (trazas, curvas) no se persiste: se
recalcula desde la telemetría en cada petición, en milisegundos.

## 5. Limitaciones conocidas y siguientes pasos

- **Tanda libre y generación de trazado** (03–03G): todavía no están. Para cronometrar, el trazado
  necesita meta y dibujo en el catálogo; Calafat Principal los tiene (V8 y V10 de circuits).
- **"Usar como referencia"** (06): de momento la referencia del HUD es siempre el récord personal.
- **Sectores** fijos (4 iguales) hasta que circuits los defina por trazado.
- **Revocación del token**: sessions solo verifica la firma, como garage. La revocación online se
  aplica indirectamente al subir, porque circuits valida el token contra identity.
- La copia de la pantalla 01 ("Las sesiones se guardan en local. Nada sube a la nube") ya no es
  cierta con este backend. Hay que cambiarla en la app.
- **Tiempos manuales**: no se pueden editar (se borran y se apuntan de nuevo). 22B enseña
  "Récord del trazado", que es un récord entre pilotos: no existe en ningún backend todavía. Que no
  compitan en clasificaciones públicas no requiere nada mientras no existan esas clasificaciones.

## 6. Tiempos manuales (antes de Ridei)

Pantallas 22–22E. Tiempos de tandas pasadas, apuntados de uno en uno (22B) o importados pegando las
notas (22C). Un tiempo manual (`ManualLapTime`, agregado aparte de `Session`) va siempre a un
trazado y a una moto, como una sesión, y lleva su origen: `OFFICIAL_TIMING`, `LAPTIMER`,
`STOPWATCH` o `APPROXIMATE`. No tiene GPS, así que:

- cuenta para el historial (22E), la evolución y el **mejor tiempo manual** de `/records` (22D);
- **no** cuenta para el récord GPS, `personalBest`, la vuelta ideal (de sesión o histórica), los
  sectores ni la vuelta de referencia del HUD. Un manual más rápido que el récord GPS no se lo quita;
- vale para trazados **sin meta ni dibujo** (Calafat *Corto*): solo se comprueba que el trazado
  exista en el catálogo;
- la moto debe estar en el garaje del piloto, pero puede ser una que ya no tiene (`disposalDate`):
  garage las sigue devolviendo. "Añádela como anterior" (22B) se hace en garage.

Se guarda la **precisión** con que se apuntó (`SECONDS` 1:52 · `TENTHS` 1:49.8 · `HUNDREDTHS`
1:14.22 · `THOUSANDTHS` 1:45.300) para mostrar el tiempo sin inventar decimales. La fecha es un día
(`LocalDate`), no puede ser futura ni anterior a 1950. Entre 10 s y 60 min por vuelta.

### 6.1 API

| Método y ruta | Pantalla | Respuesta |
|---|---|---|
| `PUT /api/v1/sessions/manual-times/{id}` | 22B "Guardar tiempo" | `201` nuevo · `200` ya existía (idempotente, el id lo genera la app) |
| `POST /api/v1/sessions/manual-times/import/preview` | 22C detectar | líneas interpretadas; no guarda nada |
| `POST /api/v1/sessions/manual-times/batch` | 22C "Guardar 3 tiempos" | todos o ninguno; `201` si alguno es nuevo · `200` |
| `GET /api/v1/sessions/manual-times?layoutId=&trackId=&motorbikeId=` | 22E "Antes de Ridei" · 22D historial | lista, fecha más reciente primero |
| `GET /api/v1/sessions/manual-times/{id}` | | detalle |
| `DELETE /api/v1/sessions/manual-times/{id}` | | `204` |

```http
PUT /api/v1/sessions/manual-times/5f0d6c1e-8a43-4f1b-9d7e-1c2b3a4d5e6f

{
  "venueId": "10000000-0000-4000-8000-000000000009",
  "layoutId": "30000000-0000-4000-8000-000000000006",
  "motorbikeId": "<id de la moto en garage>",
  "date": "2024-05-12",
  "bestLapMillis": 105300,
  "precision": "TENTHS",
  "source": "LAPTIMER",
  "lapCount": 12, "trackCondition": "DRY", "tyres": "Pirelli SC1",
  "otherLapsMillis": [106100, 107400], "notes": null
}
```

`precision` es opcional (si falta, la menos precisa compatible: 105300 → `TENTHS`). Todo lo que va
después de `source` es "Más datos · opcional". `otherLapsMillis` no puede tener vueltas más rápidas
que `bestLapMillis`, y `lapCount`, si se da, ha de cubrirlas. El lote es
`{"times": [{"id": "…", …mismos campos}]}`, como máximo 100.

Respuesta: `{id, venue:{id, name}, trackName, track:{id, name, type}, layout:{id, name}, motorbike,
date, bestLapMillis, precision, source, lapCount, trackCondition, tyres, otherLapsMillis, notes,
createdAt}`. `track` es `null` en los tiempos de antes de sesiones-enduro.

**Pistas `TRAIL_NETWORK` (C§1.14, R94).** Con `trackId`, `layoutId` pasa a depender de la pista:
obligatorio en un circuito cerrado con trazados (`422 LAYOUT_REQUIRED`) y prohibido en una
`TRAIL_NETWORK` o en un circuito sin trazados (`422 CATALOG_MISMATCH`). Una pista que no es del
recinto también es `CATALOG_MISMATCH`. Sin `trackId`, `layoutId` es obligatorio como antes (`400`).
Un tiempo sin trazado (`layout: null`) sale en el historial, pero **no** en `/records`.

### 6.2 Importar desde las notas

`POST …/import/preview` con `{"notes": "…"}`. El texto tiene como máximo 20 000 caracteres, 100
líneas y 30 circuitos distintos. Cada línea es una tanda con circuito, fecha y tiempo **en
cualquier orden**:

```
Calafat 12/05/24 1:45.3                 → Calafat · Velocidad · Principal, 12 may 2024, 1:45.3
Castellolí 2/6/24 1:14,22 (lluvia)      → … 2 jun 2024, 1:14.22, WET
Montmeló nacional 20-9-24 1.26.10       → … trazado Nacional, 20 sep 2024, 1:26.10
Alcarras 3/3/23 1:52                    → NEEDS_REVIEW: TRACK_AMBIGUOUS (3 pistas)
```

- **Fechas**: día/mes/año con `/`, `-` o `.`, año de 2 o 4 cifras (si las 2 cifras dan un año
  futuro, es del siglo pasado), o ISO `2024-05-12`. `12.05.24` también puede ser un tiempo: es
  fecha solo si no hay otra fecha y sí otro tiempo en la línea.
- **Tiempos**: `1:52`, `1:45.3`, `1:14,22`, `1.26.10`, `48.3` (karting). Con varios tiempos, el
  más rápido es la mejor vuelta y el resto `otherLapsMillis`.
- **Condiciones**: lluvia/mojado/pluja/wet → `WET`, húmedo/humit/damp → `DAMP`, seco/sec/dry →
  `DRY`, sueltas o entre paréntesis. El resto del paréntesis va a `notes`.
- **Circuito**: lo que queda con letras. Se busca en circuits (`GET /venues?q=`, con el token del
  piloto), primero el texto entero y luego sin la última palabra. Dentro del complejo,
  `CatalogMatcher` elige la pista y el trazado que nombre el texto. Si no nombra ninguno, coge la
  única pista y su trazado por defecto. Si hay varias pistas, no adivina.

Respuesta: `{detectedCount, readyCount, needsReviewCount, lines:[{lineNumber, text, status,
problems, circuitText, venue, trackName, layout, date, bestLapMillis, precision, otherLapsMillis,
trackCondition, notes, tracks}]}`. `status` es `READY` o `NEEDS_REVIEW`. `problems` puede traer
`MISSING_CIRCUIT`, `CIRCUIT_NOT_FOUND`, `TRACK_AMBIGUOUS`, `LAYOUT_AMBIGUOUS`, `NO_LAYOUTS`,
`MISSING_DATE`, `INVALID_DATE`, `MISSING_TIME` o `TIME_OUT_OF_RANGE`. Si hay que elegir pista o
trazado ("Elegir pista"), `tracks` trae las pistas del complejo con sus trazados
(`{id, name, discipline, type, layouts:[{id, name, isDefault}]}`; una `TRAIL_NETWORK` sale sin
trazados). Una línea que cae en una pista `TRAIL_NETWORK` es `READY` con `layout: null` y el
`trackId` de la pista, y el lote la acepta con `trackId`.

La app enseña la lista, deja corregir lo dudoso y elegir la moto y el origen para todos ("Moto para
todos · origen"). Después guarda con `POST …/batch`.

## 7. Sesiones de enduro (sesiones-enduro, F1)

Funcional y contrato: `ridei-specs/features/sesiones-enduro` (`funcional.md`, `contracte.md`;
las referencias `C§x` son del contrato y `Rnn`/`END-nn` del funcional). Plan técnico y desviaciones:
`pla-backend.md` (§4.1).

Una sesión ya no tiene por qué ir a un trazado. Puede ir a una **red de senderos**
(`TRAIL_NETWORK`, cronometrada con una **puerta**), a un circuito cerrado (como antes), o a nada.

### 7.1 Asociación, modelo y perfil

- `SessionAssociation` es la fuente de verdad del recinto, la pista y el trazado: `status`
  (`ASSOCIATED`, `NO_VENUE`, `VENUE_TIE`, `PENDING_TRACK`, `PENDING_LAYOUT_CHOICE`,
  `PENDING_LAYOUT`), `fixedLevel` (`NONE` → `LAYOUT`: hasta dónde eligió el piloto, R89; ningún
  reprocesamiento lo cambia), `candidates` (empate) y `suggestedPin` (sin recinto).
- `ProcessingPolicy` (R54) decide el **modelo** (`LAYOUT`, `NETWORK` o `NONE`) y el **perfil**
  (`OFF_ROAD` o `CIRCUIT`, con sus umbrales de precisión, hueco de vuelta y velocidad plausible).
  `Session.layout()` (el snapshot) solo existe con el modelo `LAYOUT` y un trazado cronometrable.
- `SessionProcessor` hace todo el procesamiento a partir de la telemetría y el recinto
  (`SiteVenue`: pin, perímetro, paddock, pistas con área, puerta y trazados): métricas
  (duración, tiempo en movimiento, distancia, desnivel con barómetro o GPS), paradas off-road y en
  el paddock, `outsideVenue`, vueltas de red (`NetworkLapTimer`, sentido `GATE`/`REVERSE`) o de
  trazado (`LapTimer`), y la propuesta de puerta (`GateProposer`).
- El detalle y la lista llevan los campos nuevos de C§1.8 (`processingState`, `track`,
  `association`, `timingModel`, `processingProfile`, `metrics`, `stops`, `paddockTrips`,
  `continuation`, `gateProposal`, `gateMarking`…) y las vueltas `netTimeMillis`, `direction`,
  `outsidePerimeter`, `gateStatus` y `source`. Los nulos se serializan como `null`. Con los modelos
  `NETWORK` y `NONE` no hay récord, mejor vuelta, ideal ni rango de velocidad, y la ideal, las
  curvas, la comparación y las trazas responden `422 NOT_AVAILABLE_FOR_TIMING_MODEL`.

### 7.2 Subida (C§1.7)

- `venueId`, `trackId` y `layoutId` son opcionales. Antes de asociar se siguen las fusiones del
  catálogo (`catalog_merge`, aprendidas del registro de cambios). Si algo ya no cuadra, se descarta
  ese nivel y los de debajo y la sesión se asocia sola (R13 por la traza, R62 por las áreas de
  pista). La subida no se rechaza por el catálogo.
- `fixedLevel` debe ser coherente con los ids (`400` si no). Si falta: `LAYOUT` con `layoutId`,
  si no `NONE`.
- Más de 6 h: se parte en continuaciones de 6 h como máximo (`ContinuationSplitter`), con ids UUID
  v5 deterministas (`ContinuationIds`). Un corte dentro de una pausa cierra la sesión al principio
  de la pausa. `continuesSessionId` enlaza con la anterior si es del mismo piloto; si no, se
  ignora sin error. El id se guarda aunque aún no exista (la anterior puede llegar después), pero
  el detalle, el listado y la respuesta de la subida solo muestran enlaces a sesiones que existen y
  son del mismo piloto: así no sirve para saber si un id ajeno existe (C§1.7).
- Las pausas mal formadas o solapadas se descartan sin error.
- **Cola por pista (R79, D2).** Las sesiones de una misma pista se procesan de una en una
  (`pg_try_advisory_xact_lock`). Si la pista está libre, la subida procesa y responde `201`; si
  está ocupada, guarda la sesión `PENDING`, la encola y responde `202`. `ProcessingWorker`
  (`@Scheduled`, `sessions.processing.worker-delay`, `PT1S`) vacía la cola: un error transitorio
  (circuits caído, `401`) se reintenta con espera exponencial y la pista espera; cualquier otro
  error aparca el trabajo y la pista sigue.

### 7.3 Asociar, elegir o corregir (C§1.10)

`PUT /{id}/association` con `{venueId, trackId, layoutId}` o `{noVenue: true}`. Fija el nivel más
bajo enviado y los de encima, se aplica a toda la cadena de continuaciones y reprocesa la sesión
y la pista antigua. Una sesión sin traza responde `422 SESSION_HAS_NO_SAMPLES`. El mismo cuerpo
no reprocesa nada.

### 7.4 Registro de cambios del catálogo (C§1.4)

`CatalogChangesPoller` (`@Scheduled`, `sessions.catalog-changes.poll-delay`, `PT10S`) lee
`GET /api/v1/circuits/internal/catalog-changes?after=` con el token de servicio, en lotes de 500
por transacción, con el cursor en `catalog_change_cursor` (`SELECT … FOR UPDATE`). Es idempotente
por `seq`. Cada tipo reprocesa, reasocia o solo actualiza lo que toca (tabla de C§1.4 y
`CatalogChangesConsumer`). Una entrada que el dominio rechaza se registra y se salta.

### 7.5 Puerta (C§1.9)

- La propuesta (R7, R8) se calcula al procesar y se guarda en la sesión. `confirm` la crea en
  circuits (`POST /internal/…/gate`) y reprocesa toda la pista. `discard` (`NOT_THE_START` o
  `NOT_NOW`) evita proponer cerca durante 30 días; con 2 pilotos `NOT_THE_START`, a nadie (R57) y
  sale en la cola de revisión.
- "Marcar puerta aquí" (R58, R88): `preview` cuenta los cruces del piloto en todas sus sesiones de
  la pista y orienta la línea por el sentido mayoritario. `gate-marks` con `MAJORITY` o `AS_SENT`.
- `gateProposal.discardedByMe` y `gateMarking` se calculan al leer, con el `trackContext` guardado
  al procesar (sin llamar a circuits, D11).

### 7.6 Horas de motor (C§1.11)

Cada sesión aporta su tiempo en movimiento una sola vez (`engine_hours_contribution`), también sin
recinto o pendiente. Se reemplaza al reprocesar y desaparece al borrar la sesión. Las sesiones sin
traza aportan su duración como estimada. Al arrancar, `StartupBackfillsRunner` crea las
aportaciones de las sesiones antiguas (después de rellenar su pista). Los tiempos manuales no
aportan.

### 7.7 Avisos (C§1.12)

`rider_notice`: `VENUE_CHOICE_NEEDED`, `TRACK_CHOICE_NEEDED`, `LAYOUT_CHOICE_NEEDED`, `VENUE_LOST` y
`LAYOUTS_AVAILABLE` (uno por trazado creado, con todas las sesiones afectadas). Son avisos dentro
de la app, no push. `ack` es idempotente.

### 7.8 Administración (C§1.13)

`ADMIN` (un piloto recibe `403`):

- `GET /admin/review-queue?venueId=&trackId=&page=&size=`: `GATE_DISCARDED` y `GATE_TO_FLIP`, con
  el formato y la paginación de la cola de circuits (tamaño por defecto 20). `GATE_TO_FLIP` se
  calcula al consultar, con la ventana de 90 días.
- `POST /admin/tracks/{trackId}/gate-flip-warning/dismiss` (`204`).
- `GET /admin/tracks/{trackId}/gate-impact`: vueltas y pilotos que perderían la puerta;
  `variantCount` es 0 hasta F2.

### 7.9 Errores nuevos (con `code`)

| Estado | `code` |
|---|---|
| `409` | `GATE_ALREADY_EXISTS`, `NO_GATE_PROPOSAL` (también si, al confirmar, circuits ya no tiene la pista o el recinto) |
| `422` | `NOT_A_TRAIL_NETWORK`, `GATE_PROPOSALS_DISABLED`, `GATE_DIRECTION_REQUIRED`, `GATE_DIRECTION_DECIDED`, `CATALOG_MISMATCH`, `LAYOUT_REQUIRED`, `SESSION_HAS_NO_SAMPLES` (antes sin `code`), `NOT_AVAILABLE_FOR_TIMING_MODEL` |
| `404` | aviso inexistente o de otro piloto |
| `503` | circuits rechaza el token de servicio (`401`/`403`): es una avería nuestra, no del piloto. Con el token del piloto, un `401` de circuits sigue siendo `401` |
