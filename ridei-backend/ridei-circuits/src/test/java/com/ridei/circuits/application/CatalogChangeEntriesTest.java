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

import com.ridei.circuits.domain.model.CatalogChange;
import com.ridei.circuits.domain.model.CatalogChangeType;
import com.ridei.circuits.domain.model.CatalogFixtures;
import com.ridei.circuits.domain.model.Direction;
import com.ridei.circuits.domain.model.Discipline;
import com.ridei.circuits.domain.model.Layout;
import com.ridei.circuits.domain.model.Track;
import com.ridei.circuits.domain.model.TrackCorrection;
import com.ridei.circuits.domain.model.Venue;

/** Entrades que deixen al registre els casos d'ús que ja existien (C§1.4) i la seva lectura. */
class CatalogChangeEntriesTest {

    private final InMemoryVenueRepository repository = new InMemoryVenueRepository();
    private final RecordingEventPublisher events = new RecordingEventPublisher();
    private final InMemoryCatalogChangeLog changeLog = new InMemoryCatalogChangeLog();
    private final Clock clock = Clock.fixed(NOW.plusSeconds(60), ZoneOffset.UTC);

    private Venue alcarras;

    @BeforeEach
    void setUp() {
        alcarras = repository.given(CatalogFixtures.venue("Alcarràs", CatalogFixtures.ALCARRAS,
            CatalogFixtures.track(Discipline.KARTING, "Karting llarg")));
    }

    @Test
    @DisplayName("END-94 — afegir un traçat a un circuit tancat deixa LAYOUT_CREATED amb el traçat; afegir una pista no en deixa cap")
    void layoutCreated() {
        Track track = onlyTrack(alcarras);
        new AddTrackToVenueService(repository, events, changeLog, clock)
            .addTrack(new AddTrackToVenueCommand(alcarras.getId(), CatalogFixtures.track(Discipline.MOTOCROSS, "Motocross")));
        Layout layout = new AddLayoutToTrackService(repository, events, changeLog, clock)
            .addLayout(new AddLayoutToTrackCommand(alcarras.getId(), track.getId(),
                CatalogFixtures.layout("Llarg", 1200, 9, Direction.CLOCKWISE)));

        assertThat(changeLog.entries).singleElement().satisfies(entry -> {
            CatalogChange change = entry.change();
            assertThat(change.type()).isEqualTo(CatalogChangeType.LAYOUT_CREATED);
            assertThat(change.trackId()).isEqualTo(track.getId());
            assertThat(change.layoutId()).isEqualTo(layout.getId());
        });
    }

    @Test
    @DisplayName("I12 i C§1.4 — canviar la disciplina d'una pista deixa TRACK_DISCIPLINE_CHANGED i no canvia el tipus")
    void disciplineChanged() {
        Track track = onlyTrack(alcarras);
        new CorrectCatalogService(repository, events, changeLog, clock)
            .update(new UpdateTrackCommand(alcarras.getId(), track.getId(), new TrackCorrection(Discipline.ENDURO, null)));

        assertThat(changeLog.types()).containsExactly(CatalogChangeType.TRACK_DISCIPLINE_CHANGED);
        assertThat(track.isTrailNetwork()).isFalse();
    }

    @Test
    @DisplayName("C§1.4 — la lectura torna les entrades després d'after i lastSeq; buida, lastSeq = after")
    void readsAfterSeq() {
        Venue moia = repository.given(moiaVenue());
        CreateRiderGateService rider = new CreateRiderGateService(repository, events, changeLog, clock);
        rider.createRiderGate(new CreateRiderGateCommand(moia.getId(), onlyTrack(moia).getId(), gate(0, 12, 0)));
        new AdminGateService(repository, events, changeLog, clock).verifyGate(moia.getId(), onlyTrack(moia).getId());
        ListCatalogChangesService list = new ListCatalogChangesService(changeLog);

        CatalogChanges all = list.list(0, 500);
        CatalogChanges rest = list.list(1, 500);
        CatalogChanges none = list.list(2, 500);

        assertThat(all.changes()).hasSize(2);
        assertThat(all.lastSeq()).isEqualTo(2);
        assertThat(rest.changes()).singleElement().satisfies(entry -> assertThat(entry.seq()).isEqualTo(2));
        assertThat(none.changes()).isEmpty();
        assertThat(none.lastSeq()).isEqualTo(2);
        assertThatThrownBy(() -> list.list(-1, 10)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> list.list(0, 1001)).isInstanceOf(IllegalArgumentException.class);
        assertThat(List.of(list.list(0, 1).changes().size())).containsExactly(1);
    }
}
