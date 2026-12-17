package com.ridei.sessions.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.sessions.domain.SpeedFixture;
import com.ridei.sessions.domain.model.Conditions;
import com.ridei.sessions.domain.model.Lap;
import com.ridei.sessions.domain.model.LapTiming;
import com.ridei.sessions.domain.model.LapValidity;
import com.ridei.sessions.domain.model.LayoutId;
import com.ridei.sessions.domain.model.LayoutSnapshot;
import com.ridei.sessions.domain.model.ManualLapEntry;
import com.ridei.sessions.domain.model.ManualLapTime;
import com.ridei.sessions.domain.model.ManualLapTimeId;
import com.ridei.sessions.domain.model.MotorbikeId;
import com.ridei.sessions.domain.model.MotorbikeSnapshot;
import com.ridei.sessions.domain.model.PersonalRecord;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.SpeedRange;
import com.ridei.sessions.domain.model.TimeSource;

/** Rango de velocidad del récord y datos para desempatar la velocidad máxima (R10, R18, C8). */
class PersonalRecordsTest {

    private static final RiderId ROGER = RiderId.of("20000000-0000-4000-8000-000000000001");
    private static final MotorbikeSnapshot A = bike("40000000-0000-4000-8000-00000000000a", "Moto A");
    private static final MotorbikeSnapshot B = bike("40000000-0000-4000-8000-00000000000b", "Moto B");
    private static final MotorbikeSnapshot C = bike("40000000-0000-4000-8000-00000000000c", "Moto C");
    private static final LayoutSnapshot OVAL = SpeedFixture.LAYOUT;
    private static final LayoutSnapshot OTHER = new LayoutSnapshot(SpeedFixture.VENUE_ID, "Alcarràs", "Pista",
        LayoutId.of("30000000-0000-4000-8000-0000000000bb"), "Llarg", SpeedFixture.GEOMETRY);

    @Test
    @DisplayName("VEL-10 — dos sesiones + una vuelta no válida + un tiempo manual → (70,0–251,2)")
    void recordRangeIgnoresInvalidLapsAndManualTimes() {
        Session first = session(OVAL, A, "2026-03-01T09:00:00Z", valid(70, 240, false));
        Session second = session(OVAL, A, "2026-04-01T09:00:00Z", valid(72, 251.2, false),
            lap(LapValidity.TOO_LONG, new SpeedRange(5, 255), false));

        PersonalRecord record = only(PersonalRecords.of(List.of(second, first), List.of(manual(OVAL, A))));

        assertThat(record.speed()).hasValue(new SpeedRange(70.0, 251.2));
        assertThat(record.maxSpeedReachedAt()).hasValue(Instant.parse("2026-04-01T09:00:00Z"));
        assertThat(record.firstSessionStartedAt()).hasValue(Instant.parse("2026-03-01T09:00:00Z"));
    }

    @Test
    @DisplayName("VEL-11 — solo tiempos manuales: sin rango, sin maxSpeedReachedAt y sin firstSessionStartedAt")
    void onlyManualTimes() {
        PersonalRecord record = only(PersonalRecords.of(List.of(), List.of(manual(OVAL, A))));

        assertThat(record.speed()).isEmpty();
        assertThat(record.maxSpeedReachedAt()).isEmpty();
        assertThat(record.firstSessionStartedAt()).isEmpty();
    }

    @Test
    @DisplayName("VEL-29 — A y B a 240,0: maxSpeedReachedAt 2026-06-10 y 2026-05-10, primeras sesiones 2026-03-01 y 2026-04-01; C a 0 tal cual")
    void tieBreakData() {
        List<Session> sessions = List.of(
            session(OVAL, A, "2026-03-01T09:00:00Z", valid(80, 230, false)),
            session(OVAL, A, "2026-06-10T09:00:00Z", valid(80, 240, false)),
            session(OVAL, A, "2026-07-01T09:00:00Z", valid(80, 240, false)),
            session(OVAL, B, "2026-04-01T09:00:00Z", valid(80, 235, false)),
            session(OVAL, B, "2026-05-10T09:00:00Z", valid(80, 240, false)),
            session(OVAL, C, "2026-05-01T09:00:00Z", valid(0, 0, false)));

        List<PersonalRecord> records = PersonalRecords.of(sessions, List.of());

        PersonalRecord a = of(records, A);
        PersonalRecord b = of(records, B);
        PersonalRecord c = of(records, C);
        assertThat(a.speed().orElseThrow().maxKmh()).isEqualTo(240.0);
        assertThat(b.speed().orElseThrow().maxKmh()).isEqualTo(240.0);
        assertThat(a.maxSpeedReachedAt()).hasValue(Instant.parse("2026-06-10T09:00:00Z"));
        assertThat(b.maxSpeedReachedAt()).hasValue(Instant.parse("2026-05-10T09:00:00Z"));
        assertThat(a.firstSessionStartedAt()).hasValue(Instant.parse("2026-03-01T09:00:00Z"));
        assertThat(b.firstSessionStartedAt()).hasValue(Instant.parse("2026-04-01T09:00:00Z"));
        assertThat(c.speed()).hasValue(new SpeedRange(0.0, 0.0));
        assertThat(c.maxSpeedReachedAt()).hasValue(Instant.parse("2026-05-01T09:00:00Z"));
    }

    @Test
    @DisplayName("VEL-34 — dos geometrías del mismo trazado → (70,0–251,2)")
    void recordRangeAcrossGeometries() {
        Session before = session(OVAL, A, "2026-03-01T09:00:00Z", valid(70, 240, false));
        Session after = session(SpeedFixture.layout(SpeedFixture.LONGER_GEOMETRY), A, "2026-04-01T09:00:00Z", valid(72, 251.2, false));

        PersonalRecord record = only(PersonalRecords.of(List.of(before, after), List.of()));

        assertThat(record.speed()).hasValue(new SpeedRange(70.0, 251.2));
    }

    @Test
    @DisplayName("VEL-36 — una vuelta con parada no cuenta para el récord: (78,0–250,0)")
    void lapsWithAStopDoNotCount() {
        Session session = session(OVAL, A, "2026-03-01T09:00:00Z",
            valid(80, 250, false), valid(78, 248, false), valid(2, 252, true));

        PersonalRecord record = only(PersonalRecords.of(List.of(session), List.of()));

        assertThat(record.speed()).hasValue(new SpeedRange(78.0, 250.0));
    }

    @Test
    @DisplayName("Una sesión sin vueltas válidas cuenta para firstSessionStartedAt; sin rango no hay maxSpeedReachedAt")
    void firstSessionWithoutValidLaps() {
        Session noValid = session(OVAL, A, "2026-02-01T09:00:00Z", lap(LapValidity.TOO_SHORT, new SpeedRange(50, 200), false));
        Session noSpeed = session(OVAL, A, "2026-03-01T09:00:00Z", lap(LapValidity.VALID, null, null));

        PersonalRecord record = only(PersonalRecords.of(List.of(noSpeed, noValid), List.of()));

        assertThat(record.speed()).isEmpty();
        assertThat(record.maxSpeedReachedAt()).isEmpty();
        assertThat(record.firstSessionStartedAt()).hasValue(Instant.parse("2026-02-01T09:00:00Z"));
    }

    @Test
    @DisplayName("VEL-56 — la misma moto en dos trazados a 247,3: maxSpeedReachedAt 2026-05-10 y 2026-04-02")
    void sameBikeOnTwoLayouts() {
        List<Session> sessions = List.of(
            session(OVAL, A, "2026-03-01T09:00:00Z", valid(80, 240, false)),
            session(OVAL, A, "2026-05-10T09:00:00Z", valid(80, 247.3, false)),
            session(OTHER, A, "2026-04-02T09:00:00Z", valid(80, 247.3, false)));

        List<PersonalRecord> records = PersonalRecords.of(sessions, List.of());

        assertThat(records).hasSize(2);
        PersonalRecord oval = records.stream().filter(r -> r.layout().layoutId().equals(OVAL.layoutId())).findFirst().orElseThrow();
        PersonalRecord other = records.stream().filter(r -> r.layout().layoutId().equals(OTHER.layoutId())).findFirst().orElseThrow();
        assertThat(oval.maxSpeedReachedAt()).hasValue(Instant.parse("2026-05-10T09:00:00Z"));
        assertThat(other.maxSpeedReachedAt()).hasValue(Instant.parse("2026-04-02T09:00:00Z"));
    }

    // ── Ayudas ─────────────────────────────────────────────────────────────────────────

    private static Session session(LayoutSnapshot layout, MotorbikeSnapshot bike, String startedAt, Lap... laps) {
        Instant start = Instant.parse(startedAt);
        List<Lap> numbered = new ArrayList<>();
        for (int i = 0; i < laps.length; i++) {
            Lap l = laps[i];
            numbered.add(new Lap(i + 1, start.plusSeconds(60 + 120L * i), l.durationMillis(), l.sectorMillis(),
                l.distanceMeters(), l.validity(), l.speed(), l.hasStop()));
        }
        return Session.reconstitute(SessionId.newId(), ROGER, layout, bike, "Tanda", Conditions.UNKNOWN, null, null,
            start, start.plusSeconds(3600), new LapTiming(numbered, SpeedFixture.GEOMETRY.sectorCount(), false), start, start);
    }

    private static Lap valid(double min, double max, boolean hasStop) {
        return lap(LapValidity.VALID, new SpeedRange(min, max), hasStop);
    }

    private static Lap lap(LapValidity validity, SpeedRange speed, Boolean hasStop) {
        return new Lap(1, Instant.EPOCH, 112_000, List.of(28_000L, 28_000L, 28_000L, 28_000L), 2_340, validity, speed, hasStop);
    }

    private static ManualLapTime manual(LayoutSnapshot layout, MotorbikeSnapshot bike) {
        return ManualLapTime.reconstitute(ManualLapTimeId.newId(), ROGER, layout.ref(), bike,
            new ManualLapEntry(LocalDate.of(2024, 5, 12), 100_000, null, TimeSource.LAPTIMER, null, null, null, null, null),
            Instant.parse("2026-01-01T00:00:00Z"));
    }

    private static MotorbikeSnapshot bike(String id, String name) {
        return new MotorbikeSnapshot(MotorbikeId.of(id), name, "SPORT", "ASPHALT");
    }

    private static PersonalRecord only(List<PersonalRecord> records) {
        assertThat(records).hasSize(1);
        return records.get(0);
    }

    private static PersonalRecord of(List<PersonalRecord> records, MotorbikeSnapshot bike) {
        return records.stream().filter(r -> r.motorbike().motorbikeId().equals(bike.motorbikeId())).findFirst().orElseThrow();
    }
}
