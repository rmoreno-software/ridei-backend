package com.ridei.circuits.domain.model;

import static com.ridei.circuits.domain.model.CatalogFixtures.MONTMELO;
import static com.ridei.circuits.domain.model.CatalogFixtures.NOW;
import static com.ridei.circuits.domain.model.CatalogFixtures.layout;
import static com.ridei.circuits.domain.model.CatalogFixtures.montmelo;
import static com.ridei.circuits.domain.model.CatalogFixtures.onlyTrack;
import static com.ridei.circuits.domain.model.CatalogFixtures.track;
import static com.ridei.circuits.domain.model.CatalogFixtures.venue;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.circuits.domain.event.DomainEvent;
import com.ridei.circuits.domain.event.LayoutMerged;
import com.ridei.circuits.domain.event.TrackMerged;
import com.ridei.circuits.domain.event.VenueMerged;
import com.ridei.circuits.domain.exception.InvalidMergeException;

class VenueMergeTest {

    private static final Instant LATER = NOW.plusSeconds(60);

    private Venue target;
    private Venue source;
    private Track targetRoad;
    private Track sourceRoad;
    private Track sourceKarting;
    private Layout targetGp;

    @BeforeEach
    void setUp() {
        target = montmelo();
        targetRoad = onlyTrack(target);
        targetGp = targetRoad.defaultLayout().orElseThrow();

        source = venue("Circuito Montmeló", MONTMELO, track(Discipline.ROAD_RACING, "Pista de velocidad"),
            layout("Gran Premio F1", 4660, 14, Direction.CLOCKWISE));
        sourceRoad = onlyTrack(source);
        source.addLayout(sourceRoad.getId(), layout("Escuela", 1650, 6, Direction.CLOCKWISE), NOW);
        sourceKarting = source.addTrack(track(Discipline.KARTING, "Karting"), NOW);

        target.pullDomainEvents();
        source.pullDomainEvents();
    }

    @Test
    void movesEveryTrackKeepingItsId() {
        source.mergeInto(target, LATER);

        assertThat(source.getStatus()).isEqualTo(CatalogStatus.MERGED);
        assertThat(source.getMergedInto()).isEqualTo(target.getId());
        assertThat(source.getTracks()).isEmpty();
        assertThat(target.getTracks()).extracting(Track::getId)
            .containsExactly(targetRoad.getId(), sourceRoad.getId(), sourceKarting.getId());
    }

    @Test
    void conflictingTracksAreMergedTogetherWithTheirLayouts() {
        Layout sourceGp = sourceRoad.getLayouts().get(0);
        Layout escuela = sourceRoad.getLayouts().get(1);

        source.mergeInto(target, LATER);

        assertThat(sourceRoad.getStatus()).isEqualTo(CatalogStatus.MERGED);
        assertThat(sourceRoad.getMergedInto()).isEqualTo(targetRoad.getId());
        assertThat(sourceGp.getMergedInto()).isEqualTo(targetGp.getId());
        assertThat(targetRoad.activeLayouts()).containsExactly(targetGp, escuela);
        assertThat(targetRoad.defaultLayout()).contains(targetGp);
        assertThat(target.activeTracks()).extracting(Track::getDiscipline)
            .containsExactly(Discipline.ROAD_RACING, Discipline.KARTING);
    }

    @Test
    void publishesVenueTrackAndLayoutMergeEvents() {
        Layout sourceGp = sourceRoad.getLayouts().get(0);
        Layout escuela = sourceRoad.getLayouts().get(1);

        source.mergeInto(target, LATER);
        List<DomainEvent> events = source.pullDomainEvents();

        assertThat(events).containsExactly(
            new TrackMerged(sourceRoad.getId(), targetRoad.getId(), target.getId(), List.of(escuela.getId()), LATER, source.getId()),
            new LayoutMerged(sourceGp.getId(), targetGp.getId(), targetRoad.getId(), LATER,
                source.getId(), sourceRoad.getId(), target.getId()),
            new VenueMerged(source.getId(), target.getId(), List.of(sourceRoad.getId(), sourceKarting.getId()), LATER)
        );
    }

    @Test
    void touchesBothAggregates() {
        source.mergeInto(target, LATER);

        assertThat(source.getUpdatedAt()).isEqualTo(LATER);
        assertThat(target.getUpdatedAt()).isEqualTo(LATER);
    }

    @Test
    void cannotMergeIntoItself() {
        assertThatThrownBy(() -> target.mergeInto(target, LATER)).isInstanceOf(InvalidMergeException.class);
    }

    @Test
    void tracksOfDifferentDisciplinesCannotBeMerged() {
        assertThatThrownBy(() -> source.mergeTrackInto(sourceKarting.getId(), target, targetRoad.getId(), LATER))
            .isInstanceOf(InvalidMergeException.class);
    }

    @Test
    void mergeTrackAcrossVenuesLeavesTheSourceTrackMergedInItsVenue() {
        source.mergeTrackInto(sourceRoad.getId(), target, targetRoad.getId(), LATER);

        assertThat(source.getStatus()).isEqualTo(CatalogStatus.PENDING_REVIEW);
        assertThat(source.track(sourceRoad.getId()).getStatus()).isEqualTo(CatalogStatus.MERGED);
        assertThat(targetRoad.activeLayouts()).hasSize(2);
    }

    @Test
    void layoutsOfDifferentTracksCannotBeMergedDirectly() {
        Track karting = target.addTrack(track(Discipline.KARTING, "Karting"), LATER);
        Layout kart = target.addLayout(karting.getId(), layout("Largo", 1200, 10, Direction.CLOCKWISE), LATER);

        assertThatThrownBy(() -> target.mergeLayouts(kart.getId(), targetGp.getId(), LATER))
            .isInstanceOf(InvalidMergeException.class);
    }

    @Test
    @DisplayName("C§1.4 — les fusions deixen entrades amb l'origen i el destí (TRACK_MERGED, LAYOUT_MERGED, VENUE_MERGED)")
    void mergeEventsBecomeCatalogChanges() {
        Layout sourceGp = sourceRoad.getLayouts().get(0);
        source.mergeInto(target, LATER);

        List<CatalogChange> changes = source.pullDomainEvents().stream().map(CatalogChange::from)
            .flatMap(java.util.Optional::stream).toList();

        assertThat(changes).extracting(CatalogChange::type).containsExactly(
            CatalogChangeType.TRACK_MERGED, CatalogChangeType.LAYOUT_MERGED, CatalogChangeType.VENUE_MERGED);
        assertThat(changes.get(1)).isEqualTo(new CatalogChange(CatalogChangeType.LAYOUT_MERGED, source.getId(), sourceRoad.getId(),
            sourceGp.getId(), target.getId(), targetRoad.getId(), targetGp.getId(), LATER));
    }

    @org.junit.jupiter.api.Nested
    class TrailNetworks {

        @Test
        @DisplayName("END-101 a — dues pistes TRAIL_NETWORK del mateix recinte: 422 i no canvia res")
        void trailNetworkTracksAreNotMerged() {
            Venue moia = CatalogFixtures.moiaVenue();
            Track corriols = CatalogFixtures.onlyTrack(moia);
            Track other = moia.addTrack(CatalogFixtures.track(Discipline.ENDURO, "Zona alta"), LATER);

            assertThatThrownBy(() -> moia.mergeTrackInto(other.getId(), moia, corriols.getId(), LATER))
                .isInstanceOf(com.ridei.circuits.domain.exception.MergeNotSupportedForTrailNetworkException.class);
            assertThat(other.isActive()).isTrue();
        }

        @Test
        @DisplayName("END-101 b — un recinte amb perímetre no es fusiona")
        void venueWithPerimeterIsNotMerged() {
            Venue withPerimeter = CatalogFixtures.venue("Montmeló", CatalogFixtures.MONTMELO, CatalogFixtures.track(Discipline.KARTING, "Karting"));
            withPerimeter.setPerimeter(CatalogFixtures.rect(-100, -100, 100, 100), false, List.of(), LATER);

            assertThatThrownBy(() -> withPerimeter.mergeInto(target, LATER))
                .isInstanceOf(com.ridei.circuits.domain.exception.MergeNotSupportedForTrailNetworkException.class);
            assertThatThrownBy(() -> source.mergeInto(withPerimeter, LATER))
                .isInstanceOf(com.ridei.circuits.domain.exception.MergeNotSupportedForTrailNetworkException.class);
            assertThat(withPerimeter.isActive()).isTrue();
            assertThat(source.isActive()).isTrue();
        }

        @Test
        @DisplayName("END-101 c — dos recintes amb una pista TRAIL_NETWORK que es fusionaria sola: 422")
        void venuesWithTrailNetworksAreNotMerged() {
            Venue a = CatalogFixtures.venue("Enduro A", CatalogFixtures.MOIA, CatalogFixtures.track(Discipline.ENDURO, "Corriols"));
            Venue b = CatalogFixtures.venue("Enduro B", CatalogFixtures.MOIA, CatalogFixtures.track(Discipline.ENDURO, "Corriols"));

            assertThatThrownBy(() -> a.mergeInto(b, LATER))
                .isInstanceOf(com.ridei.circuits.domain.exception.MergeNotSupportedForTrailNetworkException.class);
            assertThat(a.isActive()).isTrue();
            assertThat(CatalogFixtures.onlyTrack(a).isActive()).isTrue();
        }

        @Test
        @DisplayName("END-101 d — dues pistes de velocitat de recintes sense perímetre ni paddock es fusionen com ara")
        void closedCircuitsStillMerge() {
            source.mergeTrackInto(sourceRoad.getId(), target, targetRoad.getId(), LATER);

            assertThat(sourceRoad.getStatus()).isEqualTo(CatalogStatus.MERGED);
        }
    }
}
