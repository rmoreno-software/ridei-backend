-- sesiones-enduro (F1): tipus de pista, perímetre, paddock, àrees de pista, porta i registre de
-- canvis del catàleg. Pla backend §1.2 "Esquema V11".

-- ── Tipus de pista (R1, C§1.1) ──────────────────────────────────────────────────────────
ALTER TABLE track ADD COLUMN type VARCHAR(20) NOT NULL DEFAULT 'CLOSED_CIRCUIT';
ALTER TABLE track ADD CONSTRAINT ck_track_type CHECK (type IN ('CLOSED_CIRCUIT', 'TRAIL_NETWORK'));

-- Migració de dades (C§1.15, END-15): les pistes ENDURO sense cap traçat actiu passen a ser
-- xarxes de corriols; la resta queden circuit tancat.
UPDATE track t SET type = 'TRAIL_NETWORK'
WHERE t.discipline = 'ENDURO'
  AND t.status <> 'MERGED'
  AND NOT EXISTS (SELECT 1 FROM layout l WHERE l.track_id = t.id AND l.status <> 'MERGED');


-- "No proposar-ne cap més" (R60). Sempre FALSE en un circuit tancat.
ALTER TABLE track ADD COLUMN gate_proposals_disabled BOOLEAN NOT NULL DEFAULT FALSE;

-- ── Perímetre del recinte (R4). NULL = pendent ───────────────────────────────────────────
ALTER TABLE venue ADD COLUMN perimeter geometry(Polygon, 4326);

-- ── Paddock (R5) i àrees de pista (R56) ───────────────────────────────────────────────────
-- Un element que queda tot fora del perímetre s'arxiva (archived_at) i es pot recuperar amb el
-- mateix id (R85); el que esborra l'administrador (C§1.2) s'esborra de la taula. Un sol actiu per recinte / pista. Les restriccions són d'exclusió
-- DEFERRABLE (equivalents a un índex únic parcial) perquè un mateix canvi de perímetre pot
-- arxivar un element i recuperar-ne un altre, i Hibernate no garanteix l'ordre dels UPDATE.
CREATE TABLE venue_paddock (
    id          UUID PRIMARY KEY,
    venue_id    UUID NOT NULL REFERENCES venue (id),
    polygon     geometry(Polygon, 4326) NOT NULL,
    archived_at TIMESTAMPTZ,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ex_venue_paddock_one_active EXCLUDE USING btree (venue_id WITH =)
        WHERE (archived_at IS NULL) DEFERRABLE INITIALLY DEFERRED
);
CREATE INDEX idx_venue_paddock_venue ON venue_paddock (venue_id);

CREATE TABLE track_area (
    id          UUID PRIMARY KEY,
    track_id    UUID NOT NULL REFERENCES track (id),
    polygon     geometry(Polygon, 4326) NOT NULL,
    archived_at TIMESTAMPTZ,
    CONSTRAINT ex_track_area_one_active EXCLUDE USING btree (track_id WITH =)
        WHERE (archived_at IS NULL) DEFERRABLE INITIALLY DEFERRED
);
CREATE INDEX idx_track_area_track ON track_area (track_id);

-- ── Porta d'una pista TRAIL_NETWORK (R6) ─────────────────────────────────────────────────
-- [left, right] mirant en el sentit de la porta. Una porta esborrada (R60) s'esborra de la
-- taula; una porta que queda fora del perímetre s'arxiva. La restricció d'una sola porta
-- activa per pista és la darrera barrera de R6.
CREATE TABLE track_gate (
    id          UUID PRIMARY KEY,
    track_id    UUID NOT NULL REFERENCES track (id),
    left_lat    DOUBLE PRECISION NOT NULL,
    left_lon    DOUBLE PRECISION NOT NULL,
    right_lat   DOUBLE PRECISION NOT NULL,
    right_lon   DOUBLE PRECISION NOT NULL,
    status      VARCHAR(20) NOT NULL CHECK (status IN ('PENDING_REVIEW', 'VERIFIED')),
    archived_at TIMESTAMPTZ,
    created_at  TIMESTAMPTZ NOT NULL,
    CONSTRAINT ex_track_gate_one_active EXCLUDE USING btree (track_id WITH =)
        WHERE (archived_at IS NULL) DEFERRABLE INITIALLY DEFERRED
);
CREATE INDEX idx_track_gate_track ON track_gate (track_id);

-- ── Registre de canvis del catàleg (C§1.4, D2) ───────────────────────────────────────────
-- Cada cas d'ús d'escriptura pren pg_advisory_xact_lock abans de demanar nextval: els seq
-- s'assignen i es confirmen en ordre, i un lector mai no se'n salta cap.
CREATE SEQUENCE catalog_change_seq;

CREATE TABLE catalog_change (
    seq              BIGINT PRIMARY KEY,
    type             VARCHAR(40) NOT NULL,
    venue_id         UUID NOT NULL,
    track_id         UUID,
    layout_id        UUID,
    target_venue_id  UUID,
    target_track_id  UUID,
    target_layout_id UUID,
    occurred_at      TIMESTAMPTZ NOT NULL
);
