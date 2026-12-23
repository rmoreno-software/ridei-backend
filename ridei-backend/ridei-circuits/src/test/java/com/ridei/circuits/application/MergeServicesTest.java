package com.ridei.circuits.application;

import static com.ridei.circuits.domain.model.CatalogFixtures.MONTMELO;
import static com.ridei.circuits.domain.model.CatalogFixtures.NOW;
import static com.ridei.circuits.domain.model.CatalogFixtures.layout;
import static com.ridei.circuits.domain.model.CatalogFixtures.montmelo;
import static com.ridei.circuits.domain.model.CatalogFixtures.onlyTrack;
import static com.ridei.circuits.domain.model.CatalogFixtures.track;
import static com.ridei.circuits.domain.model.CatalogFixtures.venue;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.ZoneOffset;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.ridei.circuits.domain.event.LayoutMerged;
import com.ridei.circuits.domain.event.TrackMerged;
import com.ridei.circuits.domain.event.VenueMerged;
import com.ridei.circuits.domain.model.CatalogStatus;
import com.ridei.circuits.domain.model.Direction;
import com.ridei.circuits.domain.model.Discipline;
import com.ridei.circuits.domain.model.Track;
import com.ridei.circuits.domain.model.Venue;

class MergeServicesTest {

    private final InMemoryVenueRepository repository = new InMemoryVenueRepository();
    private final RecordingEventPublisher events = new RecordingEventPublisher();
    private final InMemoryCatalogChangeLog changeLog = new InMemoryCatalogChangeLog();
    private final Clock clock = Clock.fixed(NOW.plusSeconds(60), ZoneOffset.UTC);

    private Venue target;
    private Venue source;

    @BeforeEach
    void setUp() {
        target = repository.given(montmelo());
        Venue duplicate = venue("Montmeló", MONTMELO, track(Discipline.ROAD_RACING, "Velocidad"),
            layout("Gran Premio", 4650, 14, Direction.CLOCKWISE));
        duplicate.addTrack(track(Discipline.KARTING, "Karting"), NOW);
        source = repository.given(duplicate);
    }

    @Test
    void mergeVenuesFusesConflictingTracksSavesSourceFirstAndPublishesEvents() {
        Venue merged = new MergeVenuesService(repository, events, changeLog, clock)
            .merge(new MergeVenuesCommand(source.getId(), target.getId()));

        assertThat(repository.saves).containsExactly(source.getId(), target.getId());
        assertThat(source.getStatus()).isEqualTo(CatalogStatus.MERGED);
        assertThat(merged.activeTracks()).extracting(Track::getDiscipline)
            .containsExactly(Discipline.ROAD_RACING, Discipline.KARTING);
        assertThat(onlyTrack(merged).activeLayouts()).hasSize(1);
        assertThat(events.published)
            .hasExactlyElementsOfTypes(TrackMerged.class, LayoutMerged.class, VenueMerged.class);
    }

    @Test
    void mergeTracksAcrossVenuesSavesBothAggregates() {
        Track sourceRoad = source.activeTracks().get(0);
        Track targetRoad = onlyTrack(target);

        new MergeTracksService(repository, events, changeLog, clock)
            .merge(new MergeTracksCommand(sourceRoad.getId(), targetRoad.getId()));

        assertThat(repository.saves).containsExactly(source.getId(), target.getId());
        assertThat(sourceRoad.getMergedInto()).isEqualTo(targetRoad.getId());
        assertThat(events.published).hasExactlyElementsOfTypes(TrackMerged.class, LayoutMerged.class);
    }

    @Test
    void mergeTracksWithinOneVenueSavesItOnce() {
        Track karting = source.activeTracks().get(1);
        Track otherKarting = source.addTrack(track(Discipline.KARTING, "Kartódromo infantil"), NOW);
        source.pullDomainEvents();

        new MergeTracksService(repository, events, changeLog, clock)
            .merge(new MergeTracksCommand(otherKarting.getId(), karting.getId()));

        assertThat(repository.saves).containsExactly(source.getId());
        assertThat(otherKarting.getStatus()).isEqualTo(CatalogStatus.MERGED);
    }

    @Test
    @org.junit.jupiter.api.DisplayName("END-101 — fusionar recintes o pistes amb una TRAIL_NETWORK: 422, no es desa res i no deixa cap entrada")
    void trailNetworkMergesAreRejectedWithoutSaving() {
        Venue moia = repository.given(com.ridei.circuits.domain.model.CatalogFixtures.moiaVenue());
        Venue other = repository.given(venue("Moià 2", com.ridei.circuits.domain.model.CatalogFixtures.MOIA,
            track(Discipline.ENDURO, "Corriols")));
        repository.saves.clear();

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new MergeVenuesService(repository, events, changeLog, clock)
                .merge(new MergeVenuesCommand(other.getId(), moia.getId())))
            .isInstanceOf(com.ridei.circuits.domain.exception.MergeNotSupportedForTrailNetworkException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new MergeTracksService(repository, events, changeLog, clock)
                .merge(new MergeTracksCommand(onlyTrack(other).getId(), onlyTrack(moia).getId())))
            .isInstanceOf(com.ridei.circuits.domain.exception.MergeNotSupportedForTrailNetworkException.class);

        assertThat(repository.saves).isEmpty();
        assertThat(changeLog.entries).isEmpty();
        assertThat(other.isActive()).isTrue();
    }

    @Test
    @org.junit.jupiter.api.DisplayName("C§1.4 — una fusió de recintes deixa TRACK_MERGED, LAYOUT_MERGED i VENUE_MERGED amb l'origen i el destí")
    void mergeLeavesChangeLogEntries() {
        new MergeVenuesService(repository, events, changeLog, clock).merge(new MergeVenuesCommand(source.getId(), target.getId()));

        assertThat(changeLog.types()).containsExactly(com.ridei.circuits.domain.model.CatalogChangeType.TRACK_MERGED,
            com.ridei.circuits.domain.model.CatalogChangeType.LAYOUT_MERGED, com.ridei.circuits.domain.model.CatalogChangeType.VENUE_MERGED);
        assertThat(changeLog.entries.get(2).change().targetVenueId()).isEqualTo(target.getId());
    }
}
