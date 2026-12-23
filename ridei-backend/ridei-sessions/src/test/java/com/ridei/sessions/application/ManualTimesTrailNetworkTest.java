package com.ridei.sessions.application;

import static com.ridei.sessions.domain.CalafatFixture.R6;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.sessions.application.ManualLapTimeUseCasesTest.FakeCatalog;
import com.ridei.sessions.application.ManualLapTimeUseCasesTest.InMemoryManualLapTimes;
import com.ridei.sessions.application.SessionUseCasesTest.InMemorySessions;
import com.ridei.sessions.domain.exception.CatalogMismatchException;
import com.ridei.sessions.domain.exception.LayoutRequiredException;
import com.ridei.sessions.domain.model.CatalogVenue;
import com.ridei.sessions.domain.model.CatalogVenue.Layout;
import com.ridei.sessions.domain.model.CatalogVenue.Track;
import com.ridei.sessions.domain.model.LayoutId;
import com.ridei.sessions.domain.model.ManualLapEntry;
import com.ridei.sessions.domain.model.ManualLapTime;
import com.ridei.sessions.domain.model.ManualLapTimeId;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.TimeSource;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.model.TrackType;
import com.ridei.sessions.domain.model.VenueId;
import com.ridei.sessions.domain.port.out.GaragePort;

/** C§1.14, R94 i END-96: temps manuals en una pista TRAIL_NETWORK. */
class ManualTimesTrailNetworkTest {

    static final RiderId ROGER = SessionUseCasesTest.ROGER;
    static final TrackId CORRIOLS = TrackId.of("20000000-0000-4000-8000-000000000001");
    static final TrackId MX = TrackId.of("20000000-0000-4000-8000-000000000002");
    static final TrackId KARTING = TrackId.of("20000000-0000-4000-8000-000000000003");
    static final LayoutId NACIONAL = LayoutId.of("30000000-0000-4000-8000-000000000002");
    static final CatalogVenue MOIA = new CatalogVenue(VenueId.of("10000000-0000-4000-8000-000000000001"), "Enduro Moià", List.of(
        new Track(CORRIOLS, "Corriols", "ENDURO", TrackType.TRAIL_NETWORK, List.of()),
        new Track(MX, "MX", "MOTOCROSS", TrackType.CLOSED_CIRCUIT, List.of(new Layout(NACIONAL, "Nacional", true))),
        new Track(KARTING, "Karting", "SUPERMOTO", TrackType.CLOSED_CIRCUIT, List.of())));

    InMemoryManualLapTimes manualTimes;
    RecordManualLapTimesService record;
    ManualLapTimesService manage;
    PersonalRecordsService records;
    PreviewManualTimesImportService preview;

    @BeforeEach
    void setUp() {
        manualTimes = new InMemoryManualLapTimes();
        FakeCatalog catalog = new FakeCatalog(List.of(MOIA));
        Clock clock = Clock.fixed(Instant.parse("2026-12-22T10:00:00Z"), ZoneOffset.UTC);
        GaragePort garage = id -> id.equals(R6.motorbikeId()) ? Optional.of(R6) : Optional.empty();
        record = new RecordManualLapTimesService(manualTimes, catalog, garage, clock);
        manage = new ManualLapTimesService(manualTimes);
        records = new PersonalRecordsService(new InMemorySessions(), manualTimes);
        preview = new PreviewManualTimesImportService(catalog, clock);
    }

    private static RecordManualLapTimeCommand at(TrackId track, LayoutId layout) {
        return new RecordManualLapTimeCommand(ManualLapTimeId.newId(), ROGER, MOIA.id(), track, layout, R6.motorbikeId(),
            new ManualLapEntry(LocalDate.of(2026, 12, 20), 1_800_000, null, TimeSource.STOPWATCH, null, null, null, null, null));
    }

    @Test
    @DisplayName("END-96 i R94 — un temps en una TRAIL_NETWORK es guarda lligat a la pista, sense traçat; surt a la llista per pista i no a /records")
    void recordsATimeOnATrailNetwork() {
        ManualLapTime time = record.record(at(CORRIOLS, null)).time();

        assertThat(time.layout()).isNull();
        assertThat(time.track().id()).isEqualTo(CORRIOLS);
        assertThat(time.track().type()).isEqualTo(TrackType.TRAIL_NETWORK);
        assertThat(time.track().name()).isEqualTo("Corriols");
        assertThat(time.venue().id()).isEqualTo(MOIA.id());
        assertThat(manage.list(new ListManualLapTimesQuery(ROGER, null, CORRIOLS, null))).extracting(ManualLapTime::id).containsExactly(time.id());
        assertThat(manage.list(new ListManualLapTimesQuery(ROGER, NACIONAL, null, null))).isEmpty();
        assertThat(records.records(ROGER, null, null)).isEmpty();
    }

    @Test
    @DisplayName("C§1.14 — layoutId en una TRAIL_NETWORK, o una pista que no hi és: 422 CATALOG_MISMATCH; circuit tancat amb traçats sense layoutId: 422 LAYOUT_REQUIRED")
    void validatesTrackAndLayout() {
        assertThatThrownBy(() -> record.record(at(CORRIOLS, NACIONAL))).isInstanceOf(CatalogMismatchException.class);
        assertThatThrownBy(() -> record.record(at(TrackId.of("20000000-0000-4000-8000-0000000000ff"), null)))
            .isInstanceOf(CatalogMismatchException.class);
        assertThatThrownBy(() -> record.record(at(MX, null))).isInstanceOf(LayoutRequiredException.class);
        assertThatThrownBy(() -> record.record(at(KARTING, NACIONAL))).isInstanceOf(CatalogMismatchException.class);

        ManualLapTime onLayout = record.record(at(MX, NACIONAL)).time();
        assertThat(onLayout.layout().layoutId()).isEqualTo(NACIONAL);
        assertThat(onLayout.track().id()).isEqualTo(MX);
    }

    @Test
    @DisplayName("C§1.14 — importació: una línia d'una TRAIL_NETWORK queda READY sense traçat i amb la pista")
    void importReadyOnATrailNetwork() {
        var line = preview.preview("Moià corriols 20/12/2026 30:00.0").lines().get(0);

        assertThat(line.status()).isEqualTo(ManualTimesImportPreview.Status.READY);
        assertThat(line.match().layout()).isNull();
        assertThat(line.match().track().id()).isEqualTo(CORRIOLS);
    }

    @Test
    @DisplayName("END-25 i R49 — un temps manual no aporta hores de motor a la seva moto: les hores de M no canvien en afegir-ne")
    void manualTimesDoNotAddEngineHours() {
        ProcessingTestKit.InMemoryEngineHours engineHours = new ProcessingTestKit.InMemoryEngineHours();
        engineHours.save(new com.ridei.sessions.domain.model.EngineHoursContribution(com.ridei.sessions.domain.model.SessionId.newId(),
            ROGER, R6.motorbikeId(), R6.displayName(), Instant.parse("2026-12-01T10:00:00Z"), 5_520_000,
            com.ridei.sessions.domain.model.EngineHoursOrigin.MEASURED));
        EngineHoursService hours = new EngineHoursService(engineHours);
        var before = hours.engineHours(ROGER, R6.motorbikeId());

        record.record(at(CORRIOLS, null));
        record.record(at(MX, NACIONAL));

        assertThat(hours.engineHours(ROGER, R6.motorbikeId())).isEqualTo(before).singleElement().satisfies(m -> {
            assertThat(m.totalMillis()).isEqualTo(5_520_000);
            assertThat(m.sessionCount()).isEqualTo(1);
        });
        assertThat(manualTimes.findByRider(ROGER)).hasSize(2);
    }
}
