package com.ridei.circuits.application;

import static com.ridei.circuits.domain.model.CatalogFixtures.NOW;
import static com.ridei.circuits.domain.model.CatalogFixtures.gate;
import static com.ridei.circuits.domain.model.CatalogFixtures.moiaVenue;
import static com.ridei.circuits.domain.model.CatalogFixtures.onlyTrack;
import static com.ridei.circuits.domain.model.CatalogFixtures.rect;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.circuits.domain.exception.PaddockArchiveNotConfirmedException;
import com.ridei.circuits.domain.exception.PerimeterRequiredException;
import com.ridei.circuits.domain.model.CatalogChangeType;
import com.ridei.circuits.domain.model.GeoPolygon;
import com.ridei.circuits.domain.model.PerimeterImpact;
import com.ridei.circuits.domain.model.Track;
import com.ridei.circuits.domain.model.Venue;

/** Perímetre, paddock i àrees des dels casos d'ús (C§1.2), amb les entrades del registre (C§1.4). */
class PerimeterServiceTest {

    private static final GeoPolygon PERIMETER = rect(-2000, -2000, 2000, 2000);
    private static final GeoPolygon PADDOCK = rect(-60, -60, -10, -10);

    private final InMemoryVenueRepository repository = new InMemoryVenueRepository();
    private final RecordingEventPublisher events = new RecordingEventPublisher();
    private final InMemoryCatalogChangeLog changeLog = new InMemoryCatalogChangeLog();
    private final Clock clock = Clock.fixed(NOW.plusSeconds(60), ZoneOffset.UTC);
    private final PerimeterService perimeters = new PerimeterService(repository, events, changeLog, clock);
    private final SiteAreasService areas = new SiteAreasService(repository, events, changeLog, clock);

    private Venue moia;
    private Track corriols;

    @BeforeEach
    void setUp() {
        moia = repository.given(moiaVenue());
        corriols = onlyTrack(moia);
    }

    @Test
    @DisplayName("END-14 — paddock sense perímetre: PERIMETER_REQUIRED; amb perímetre, es desa i deixa PERIMETER_CHANGED i PADDOCK_CHANGED")
    void paddockNeedsThePerimeterFirst() {
        assertThatThrownBy(() -> areas.setPaddock(new SetPaddockCommand(moia.getId(), PADDOCK)))
            .isInstanceOf(PerimeterRequiredException.class);
        assertThat(changeLog.entries).isEmpty();

        perimeters.setPerimeter(new SetPerimeterCommand(moia.getId(), PERIMETER, false, List.of()));
        Venue saved = areas.setPaddock(new SetPaddockCommand(moia.getId(), PADDOCK));

        assertThat(saved.paddock()).isPresent();
        assertThat(changeLog.types()).containsExactly(CatalogChangeType.PERIMETER_CHANGED, CatalogChangeType.PADDOCK_CHANGED);
        assertThat(changeLog.entries).allSatisfy(entry -> assertThat(entry.change().venueId()).isEqualTo(moia.getId()));
    }

    @Test
    @DisplayName("C§1.2 — el mateix perímetre dues vegades no afegeix cap entrada (idempotent)")
    void samePerimeterTwiceLeavesNoNewEntry() {
        perimeters.setPerimeter(new SetPerimeterCommand(moia.getId(), PERIMETER, false, List.of()));
        perimeters.setPerimeter(new SetPerimeterCommand(moia.getId(), PERIMETER, false, List.of()));

        assertThat(changeLog.types()).containsExactly(CatalogChangeType.PERIMETER_CHANGED);
    }

    @Test
    @DisplayName("END-89 — reduir: sense confirmació no desa res; amb confirmació, PERIMETER_CHANGED, PADDOCK_CHANGED, TRACK_AREA_CHANGED i GATE_ARCHIVED a la mateixa crida")
    void shrinkingLeavesOneEntryPerEffect() {
        perimeters.setPerimeter(new SetPerimeterCommand(moia.getId(), PERIMETER, false, List.of()));
        areas.setPaddock(new SetPaddockCommand(moia.getId(), PADDOCK));
        areas.setTrackArea(new SetTrackAreaCommand(moia.getId(), corriols.getId(), rect(100, 100, 600, 600)));
        new AdminGateService(repository, events, changeLog, clock)
            .placeGate(new PlaceGateCommand(moia.getId(), corriols.getId(), gate(400, 410, 500)));
        int before = changeLog.entries.size();
        GeoPolygon smaller = rect(0, 0, 300, 300);

        PerimeterImpact impact = perimeters.preview(moia.getId(), smaller);
        assertThat(impact.paddockArchiveNeedsConfirmation()).isTrue();
        assertThatThrownBy(() -> perimeters.setPerimeter(new SetPerimeterCommand(moia.getId(), smaller, false, List.of())))
            .isInstanceOf(PaddockArchiveNotConfirmedException.class);
        assertThat(changeLog.entries).hasSize(before);
        assertThat(moia.getPerimeter()).isEqualTo(PERIMETER);

        perimeters.setPerimeter(new SetPerimeterCommand(moia.getId(), smaller, true, List.of()));

        assertThat(changeLog.types().subList(before, changeLog.entries.size())).containsExactlyInAnyOrder(
            CatalogChangeType.PERIMETER_CHANGED, CatalogChangeType.PADDOCK_CHANGED,
            CatalogChangeType.TRACK_AREA_CHANGED, CatalogChangeType.GATE_ARCHIVED);
        assertThat(moia.paddock()).isEmpty();
        assertThat(corriols.gate()).isEmpty();
    }

    @Test
    @DisplayName("Pla D2 — cada cas d'ús d'escriptura pren el lock del registre abans de carregar el recinte")
    void writesTakeTheChangeLogLock() {
        perimeters.setPerimeter(new SetPerimeterCommand(moia.getId(), PERIMETER, false, List.of()));
        areas.removePaddock(moia.getId());
        perimeters.preview(moia.getId(), PERIMETER);

        assertThat(changeLog.locks).isEqualTo(2);
    }
}
