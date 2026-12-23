-- sesiones-enduro: sessions de xarxa de corriols, associació amb el catàleg, processament
-- diferit, mètriques, parades, hores de motor, avisos i propostes de porta.
--
-- Les sessions anteriors queden com a circuit tancat, cronometrades sobre el seu traçat i amb
-- l'associació fixada als tres nivells (R89). La pista (track_id, disciplina i tipus) la resol
-- després BackfillTrackRefs a partir de layout_id (D10).

-- ── riding_session ──────────────────────────────────────────────────────────────────────────

ALTER TABLE riding_session
    ALTER COLUMN name DROP NOT NULL,
    ALTER COLUMN venue_id DROP NOT NULL,
    ALTER COLUMN venue_name DROP NOT NULL,
    ALTER COLUMN layout_id DROP NOT NULL,
    ALTER COLUMN layout_name DROP NOT NULL,
    ALTER COLUMN layout_path DROP NOT NULL,
    ALTER COLUMN finish_line DROP NOT NULL,
    ALTER COLUMN sector_count DROP NOT NULL,
    ALTER COLUMN reversed_direction DROP NOT NULL;

ALTER TABLE riding_session
    -- associació (C§1.8)
    ADD COLUMN track_id            UUID,
    ADD COLUMN track_discipline    VARCHAR(40),
    ADD COLUMN track_type          VARCHAR(20)  CHECK (track_type IN ('CLOSED_CIRCUIT', 'TRAIL_NETWORK')),
    ADD COLUMN layout_timeable     BOOLEAN,
    ADD COLUMN association_status  VARCHAR(30)  NOT NULL DEFAULT 'ASSOCIATED'
        CHECK (association_status IN ('ASSOCIATED', 'NO_VENUE', 'VENUE_TIE', 'PENDING_TRACK', 'PENDING_LAYOUT_CHOICE', 'PENDING_LAYOUT')),
    ADD COLUMN fixed_level         VARCHAR(10)  NOT NULL DEFAULT 'LAYOUT'
        CHECK (fixed_level IN ('NONE', 'VENUE', 'TRACK', 'LAYOUT')),
    -- [{"id": "…", "name": "…"}, …], només amb VENUE_TIE
    ADD COLUMN venue_candidates    JSONB,
    -- [lat, lon], només amb NO_VENUE
    ADD COLUMN suggested_pin       JSONB,
    -- processament
    ADD COLUMN timing_model        VARCHAR(10)  NOT NULL DEFAULT 'LAYOUT' CHECK (timing_model IN ('LAYOUT', 'NETWORK', 'NONE')),
    ADD COLUMN processing_profile  VARCHAR(10)  NOT NULL DEFAULT 'CIRCUIT' CHECK (processing_profile IN ('OFF_ROAD', 'CIRCUIT')),
    ADD COLUMN processing_state    VARCHAR(15)  NOT NULL DEFAULT 'PROCESSED' CHECK (processing_state IN ('PROCESSED', 'PENDING', 'REPROCESSING')),
    ADD COLUMN outside_venue       BOOLEAN      NOT NULL DEFAULT FALSE,
    -- mètriques: totes NULL si la sessió és PENDING o no té traça (R67)
    ADD COLUMN duration_ms         BIGINT       CHECK (duration_ms >= 0),
    ADD COLUMN moving_ms           BIGINT       CHECK (moving_ms >= 0),
    ADD COLUMN distance_m          BIGINT       CHECK (distance_m >= 0),
    ADD COLUMN elevation_gain_m    BIGINT,
    ADD COLUMN altitude_source     VARCHAR(10)  NOT NULL DEFAULT 'NONE' CHECK (altitude_source IN ('BAROMETER', 'GPS', 'NONE')),
    ADD COLUMN stop_count          INTEGER      CHECK (stop_count >= 0),
    -- JSONB, com layout_path
    ADD COLUMN stops               JSONB,
    ADD COLUMN paddock_trips       JSONB,
    ADD COLUMN gate_proposal       JSONB,
    ADD COLUMN pauses              JSONB,
    -- el que el processament ha fet servir de la pista (D11): gateMarking sense cridar circuits
    ADD COLUMN track_context       JSONB,
    -- continuacions (R63): sense FK, l'enllaç passa a NULL en esborrar la veïna
    ADD COLUMN previous_session_id UUID,
    ADD COLUMN next_session_id     UUID,
    -- requadre de la traça (R91)
    ADD COLUMN bbox_min_lat        DOUBLE PRECISION,
    ADD COLUMN bbox_min_lon        DOUBLE PRECISION,
    ADD COLUMN bbox_max_lat        DOUBLE PRECISION,
    ADD COLUMN bbox_max_lon        DOUBLE PRECISION;

-- Les sessions anteriors tenien traçat cronometrable.
UPDATE riding_session SET layout_timeable = TRUE WHERE layout_id IS NOT NULL;

CREATE INDEX ix_riding_session_track_started ON riding_session (track_id, started_at);
CREATE INDEX ix_riding_session_layout ON riding_session (layout_id);
CREATE INDEX ix_riding_session_bbox ON riding_session (bbox_min_lat, bbox_max_lat, bbox_min_lon, bbox_max_lon);

-- ── session_lap ─────────────────────────────────────────────────────────────────────────────

ALTER TABLE session_lap
    ALTER COLUMN started_at DROP NOT NULL,
    ALTER COLUMN duration_ms DROP NOT NULL;

ALTER TABLE session_lap DROP CONSTRAINT session_lap_duration_ms_check;
ALTER TABLE session_lap ADD CONSTRAINT session_lap_duration_ms_check CHECK (duration_ms IS NULL OR duration_ms > 0);

ALTER TABLE session_lap
    ADD COLUMN net_time_ms       BIGINT      CHECK (net_time_ms >= 0),
    ADD COLUMN direction         VARCHAR(10) CHECK (direction IN ('GATE', 'REVERSE')),
    ADD COLUMN outside_perimeter BOOLEAN,
    ADD COLUMN gate_status       VARCHAR(20) CHECK (gate_status IN ('PENDING_REVIEW', 'VERIFIED')),
    ADD COLUMN source            VARCHAR(10) NOT NULL DEFAULT 'GPS' CHECK (source IN ('GPS', 'MANUAL'));

-- ── manual_lap_time (C§1.14) ────────────────────────────────────────────────────────────────

ALTER TABLE manual_lap_time
    ALTER COLUMN layout_id DROP NOT NULL,
    ALTER COLUMN layout_name DROP NOT NULL;

ALTER TABLE manual_lap_time
    ADD COLUMN track_id   UUID,
    ADD COLUMN track_type VARCHAR(20) CHECK (track_type IN ('CLOSED_CIRCUIT', 'TRAIL_NETWORK'));

-- ── Taules noves ────────────────────────────────────────────────────────────────────────────

-- Aportació de cada sessió a les hores de motor (R50, R81). Una per sessió.
CREATE TABLE engine_hours_contribution (
    session_id     UUID         PRIMARY KEY REFERENCES riding_session (id) ON DELETE CASCADE,
    rider_id       UUID         NOT NULL,
    motorbike_id   UUID         NOT NULL,
    motorbike_name VARCHAR(200) NOT NULL,
    session_started_at TIMESTAMPTZ NOT NULL,
    millis         BIGINT       NOT NULL CHECK (millis >= 0),
    origin         VARCHAR(10)  NOT NULL CHECK (origin IN ('MEASURED', 'ESTIMATED'))
);

CREATE INDEX ix_engine_hours_rider_motorbike ON engine_hours_contribution (rider_id, motorbike_id);

-- Avisos dins de l'app (C§1.12).
CREATE TABLE rider_notice (
    id              UUID        PRIMARY KEY,
    rider_id        UUID        NOT NULL,
    type            VARCHAR(30) NOT NULL
        CHECK (type IN ('VENUE_CHOICE_NEEDED', 'TRACK_CHOICE_NEEDED', 'LAYOUT_CHOICE_NEEDED', 'VENUE_LOST', 'LAYOUTS_AVAILABLE')),
    session_ids     UUID[]      NOT NULL,
    -- traçat creat, per deduplicar LAYOUTS_AVAILABLE per traçat i pilot (R93)
    layout_id       UUID,
    created_at      TIMESTAMPTZ NOT NULL,
    acknowledged_at TIMESTAMPTZ
);

CREATE INDEX ix_rider_notice_rider_unread ON rider_notice (rider_id, created_at DESC) WHERE acknowledged_at IS NULL;
CREATE UNIQUE INDEX ux_rider_notice_layouts_available ON rider_notice (rider_id, layout_id) WHERE type = 'LAYOUTS_AVAILABLE';

-- Propostes de porta descartades per un pilot (R58). proposal_key identifica la línia proposada.
CREATE TABLE gate_discard (
    track_id      UUID             NOT NULL,
    rider_id      UUID             NOT NULL,
    proposal_key  VARCHAR(100)     NOT NULL,
    left_lat      DOUBLE PRECISION NOT NULL,
    left_lon      DOUBLE PRECISION NOT NULL,
    right_lat     DOUBLE PRECISION NOT NULL,
    right_lon     DOUBLE PRECISION NOT NULL,
    reason        VARCHAR(20)      NOT NULL CHECK (reason IN ('NOT_THE_START', 'NOT_NOW')),
    discarded_at  TIMESTAMPTZ      NOT NULL,
    PRIMARY KEY (track_id, rider_id, proposal_key, reason)
);

-- Creuaments de la porta, per al sentit majoritari (R88). Es reemplacen en reprocessar la sessió.
CREATE TABLE gate_crossing (
    session_id UUID        NOT NULL REFERENCES riding_session (id) ON DELETE CASCADE,
    rider_id   UUID        NOT NULL,
    track_id   UUID        NOT NULL,
    gate_id    UUID        NOT NULL,
    crossed_at TIMESTAMPTZ NOT NULL,
    direction  VARCHAR(10) NOT NULL CHECK (direction IN ('GATE', 'REVERSE'))
);

CREATE INDEX ix_gate_crossing_session ON gate_crossing (session_id);
CREATE INDEX ix_gate_crossing_gate_time ON gate_crossing (track_id, gate_id, crossed_at);

-- Avisos GATE_TO_FLIP desestimats (D8).
CREATE TABLE gate_flip_dismissal (
    track_id     UUID        NOT NULL,
    gate_id      UUID        NOT NULL,
    dismissed_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (track_id, gate_id)
);

-- Cursor del registre de canvis del catàleg (C§1.4). Una sola fila.
CREATE TABLE catalog_change_cursor (
    id       SMALLINT PRIMARY KEY CHECK (id = 1),
    last_seq BIGINT   NOT NULL CHECK (last_seq >= 0)
);

INSERT INTO catalog_change_cursor (id, last_seq) VALUES (1, 0);

-- Cua de processament per pista (§0.10, R79).
CREATE TABLE processing_job (
    id          BIGSERIAL   PRIMARY KEY,
    session_id  UUID        NOT NULL REFERENCES riding_session (id) ON DELETE CASCADE,
    track_id    UUID,
    kind        VARCHAR(10) NOT NULL CHECK (kind IN ('UPLOAD', 'REPROCESS')),
    order_key   BIGINT      NOT NULL,
    attempts    INTEGER     NOT NULL DEFAULT 0,
    not_before  TIMESTAMPTZ NOT NULL,
    parked_at   TIMESTAMPTZ
);

CREATE UNIQUE INDEX ux_processing_job_reprocess ON processing_job (session_id) WHERE kind = 'REPROCESS';
CREATE INDEX ix_processing_job_track ON processing_job (track_id, order_key) WHERE parked_at IS NULL;

-- Fusions de pistes i traçats del catàleg, apreses del registre de canvis (C§1.4). Circuits no
-- mostra els elements fusionats; la pujada les segueix amb aquesta taula (C§1.7, pas 0).
CREATE TABLE catalog_merge (
    kind             VARCHAR(10) NOT NULL CHECK (kind IN ('TRACK', 'LAYOUT')),
    source_id        UUID        NOT NULL,
    target_venue_id  UUID        NOT NULL,
    target_track_id  UUID        NOT NULL,
    target_layout_id UUID,
    PRIMARY KEY (kind, source_id),
    CHECK ((kind = 'LAYOUT') = (target_layout_id IS NOT NULL))
);
