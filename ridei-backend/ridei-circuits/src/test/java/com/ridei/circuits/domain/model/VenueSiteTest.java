package com.ridei.circuits.domain.model;

import static com.ridei.circuits.domain.model.CatalogFixtures.NOW;
import static com.ridei.circuits.domain.model.CatalogFixtures.alcarras;
import static com.ridei.circuits.domain.model.CatalogFixtures.gate;
import static com.ridei.circuits.domain.model.CatalogFixtures.moiaVenue;
import static com.ridei.circuits.domain.model.CatalogFixtures.onlyTrack;
import static com.ridei.circuits.domain.model.CatalogFixtures.rect;
import static com.ridei.circuits.domain.model.CatalogFixtures.track;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.ridei.circuits.domain.event.GateArchived;
import com.ridei.circuits.domain.event.GateRestored;
import com.ridei.circuits.domain.event.PaddockChanged;
import com.ridei.circuits.domain.event.PerimeterChanged;
import com.ridei.circuits.domain.event.TrackAreaChanged;
import com.ridei.circuits.domain.exception.GateAlreadyExistsException;
import com.ridei.circuits.domain.exception.NotRestorableException;
import com.ridei.circuits.domain.exception.OutsidePerimeterException;
import com.ridei.circuits.domain.exception.PaddockArchiveNotConfirmedException;
import com.ridei.circuits.domain.exception.PerimeterRequiredException;
import com.ridei.circuits.domain.model.PerimeterImpact.Effect;
import com.ridei.circuits.domain.model.PerimeterImpact.Kind;
import com.ridei.circuits.domain.model.PerimeterImpact.RestoreRef;

/** Perímetre, paddock, àrees de pista i R85 (C§1.2). */
class VenueSiteTest {

    private static final Instant LATER = NOW.plusSeconds(60);
    private static final GeoPolygon PERIMETER = rect(-2000, -2000, 2000, 2000);
    private static final GeoPolygon PADDOCK = rect(-60, -60, -10, -10);

    @Nested
    class PerimeterAndPaddock {

        @Test
        @DisplayName("END-14 / END-19 — un recinte proposat per un pilot comença sense perímetre; amb una pista TRAIL_NETWORK és necessari")
        void proposedVenueHasNoPerimeter() {
            Venue moia = moiaVenue();

            assertThat(moia.getPerimeter()).isNull();
            assertThat(moia.paddock()).isEmpty();
            assertThat(moia.perimeterRequired()).isTrue();
            assertThat(alcarras().perimeterRequired()).isFalse();
        }

        @Test
        @DisplayName("END-14 — després l'administrador hi dibuixa el perímetre i el paddock")
        void adminDrawsPerimeterAndPaddock() {
            Venue moia = moiaVenue();
            moia.pullDomainEvents();

            moia.setPerimeter(PERIMETER, false, List.of(), LATER);
            moia.setPaddock(PADDOCK, LATER);

            assertThat(moia.getPerimeter()).isEqualTo(PERIMETER);
            assertThat(moia.paddock()).get().extracting(SitePolygon::getPolygon).isEqualTo(PADDOCK);
            assertThat(moia.pullDomainEvents()).hasExactlyElementsOfTypes(PerimeterChanged.class, PaddockChanged.class);
        }

        @Test
        @DisplayName("C§1.2 — esborrar el paddock o l'àrea no els deixa arxivats: no surten com a recuperables")
        void removedElementsAreNotRestorable() {
            Venue moia = moiaVenue();
            Track corriols = onlyTrack(moia);
            moia.setPerimeter(PERIMETER, false, List.of(), LATER);
            moia.setPaddock(PADDOCK, LATER);
            moia.setTrackArea(corriols.getId(), rect(100, 100, 600, 600), LATER);

            moia.removePaddock(LATER);
            moia.removeTrackArea(corriols.getId(), LATER);

            assertThat(moia.getPaddocks()).isEmpty();
            assertThat(corriols.getAreas()).isEmpty();
            assertThat(moia.previewPerimeter(PERIMETER).restorable()).isEmpty();
        }

        @Test
        @DisplayName("END-14 — un paddock que surt del perímetre es rebutja; sense perímetre, PERIMETER_REQUIRED")
        void paddockMustBeInsideThePerimeter() {
            Venue moia = moiaVenue();
            assertThatThrownBy(() -> moia.setPaddock(PADDOCK, LATER)).isInstanceOf(PerimeterRequiredException.class);

            moia.setPerimeter(PERIMETER, false, List.of(), LATER);

            assertThatThrownBy(() -> moia.setPaddock(rect(1900, 1900, 2100, 2100), LATER))
                .isInstanceOf(OutsidePerimeterException.class);
            assertThat(moia.paddock()).isEmpty();
        }

        @Test
        @DisplayName("END-14 — repetir el mateix perímetre i paddock no deixa cap entrada nova; canviar el paddock conserva l'id")
        void idempotentWrites() {
            Venue moia = moiaVenue();
            moia.setPerimeter(PERIMETER, false, List.of(), LATER);
            moia.setPaddock(PADDOCK, LATER);
            SiteElementId paddockId = moia.paddock().orElseThrow().getId();
            moia.pullDomainEvents();

            moia.setPerimeter(PERIMETER, false, List.of(), LATER);
            moia.setPaddock(PADDOCK, LATER);
            assertThat(moia.pullDomainEvents()).isEmpty();

            moia.setPaddock(rect(-80, -80, -10, -10), LATER);
            assertThat(moia.paddock().orElseThrow().getId()).isEqualTo(paddockId);
            moia.removePaddock(LATER);
            moia.removePaddock(LATER);
            assertThat(moia.paddock()).isEmpty();
            assertThat(moia.pullDomainEvents()).hasExactlyElementsOfTypes(PaddockChanged.class, PaddockChanged.class);
        }

        @Test
        @DisplayName("END-74 — cada pista pot tenir la seva àrea dins del perímetre")
        void trackAreas() {
            Venue moia = moiaVenue();
            Track second = moia.addTrack(track(Discipline.MOTOCROSS, "MX"), LATER);
            moia.setPerimeter(PERIMETER, false, List.of(), LATER);
            moia.pullDomainEvents();

            moia.setTrackArea(onlyTrackOf(moia, Discipline.ENDURO).getId(), rect(-1500, -1500, 0, 1500), LATER);
            moia.setTrackArea(second.getId(), rect(100, -500, 1500, 500), LATER);

            assertThat(onlyTrackOf(moia, Discipline.ENDURO).area()).isPresent();
            assertThat(moia.track(second.getId()).area()).isPresent();
            assertThat(moia.pullDomainEvents()).hasExactlyElementsOfTypes(TrackAreaChanged.class, TrackAreaChanged.class);
            assertThatThrownBy(() -> moia.setTrackArea(second.getId(), rect(1900, 0, 2100, 100), LATER))
                .isInstanceOf(OutsidePerimeterException.class);
        }
    }

    @Nested
    class ShrinkAndGrow {

        @Test
        @DisplayName("END-89 — vista prèvia: paddock, àrea i porta que queden fora, i el paddock demana confirmació")
        void previewListsAffectedElements() {
            Venue moia = fullyEquipped();

            PerimeterImpact impact = moia.previewPerimeter(rect(500, 500, 2000, 2000));

            assertThat(impact.affected()).extracting(PerimeterImpact.Affected::kind, PerimeterImpact.Affected::effect)
                .containsExactlyInAnyOrder(tuple(Kind.PADDOCK, Effect.ARCHIVED), tuple(Kind.TRACK_AREA, Effect.ARCHIVED),
                    tuple(Kind.GATE, Effect.ARCHIVED));
            assertThat(impact.paddockArchiveNeedsConfirmation()).isTrue();
            assertThat(impact.restorable()).isEmpty();
        }

        @Test
        @DisplayName("END-89 — una àrea que queda en part fora es retalla")
        void partlyOutsideAreaIsClipped() {
            Venue moia = fullyEquipped();

            PerimeterImpact impact = moia.previewPerimeter(rect(-2000, -2000, 2000, 0));

            assertThat(impact.affected()).extracting(PerimeterImpact.Affected::kind, PerimeterImpact.Affected::effect)
                .contains(tuple(Kind.TRACK_AREA, Effect.CLIPPED));
        }

        @Test
        @DisplayName("END-89 — reduir sense confirmar el paddock: 409 i no canvia res")
        void shrinkingWithoutConfirmationChangesNothing() {
            Venue moia = fullyEquipped();

            assertThatThrownBy(() -> moia.setPerimeter(rect(500, 500, 2000, 2000), false, List.of(), LATER))
                .isInstanceOf(PaddockArchiveNotConfirmedException.class);
            assertThat(moia.getPerimeter()).isEqualTo(PERIMETER);
            assertThat(moia.paddock()).isPresent();
            assertThat(onlyTrack(moia).gate()).isPresent();
        }

        @Test
        @DisplayName("END-89 — reduir i tornar a ampliar: tot s'arxiva, i es recupera amb els mateixos ids")
        void shrinkThenGrow() {
            Venue moia = fullyEquipped();
            Track corriols = onlyTrack(moia);
            SiteElementId paddockId = moia.paddock().orElseThrow().getId();
            SiteElementId areaId = corriols.area().orElseThrow().getId();
            SiteElementId gateId = corriols.gate().orElseThrow().getId();
            moia.pullDomainEvents();

            moia.setPerimeter(rect(500, 500, 2000, 2000), true, List.of(), LATER);

            assertThat(moia.paddock()).isEmpty();
            assertThat(corriols.area()).isEmpty();
            assertThat(corriols.gate()).isEmpty();
            assertThat(moia.pullDomainEvents()).hasExactlyElementsOfTypes(
                PaddockChanged.class, TrackAreaChanged.class, GateArchived.class, PerimeterChanged.class);

            PerimeterImpact grow = moia.previewPerimeter(PERIMETER);
            assertThat(grow.restorable()).extracting(PerimeterImpact.Restorable::kind, PerimeterImpact.Restorable::id,
                    PerimeterImpact.Restorable::selectedByDefault)
                .containsExactlyInAnyOrder(tuple(Kind.PADDOCK, paddockId, false), tuple(Kind.TRACK_AREA, areaId, false),
                    tuple(Kind.GATE, gateId, false));

            List<RestoreRef> restore = List.of(new RestoreRef(Kind.PADDOCK, paddockId), new RestoreRef(Kind.TRACK_AREA, areaId),
                new RestoreRef(Kind.GATE, gateId));
            moia.setPerimeter(PERIMETER, false, restore, LATER);

            assertThat(moia.paddock()).get().extracting(SitePolygon::getId).isEqualTo(paddockId);
            assertThat(corriols.area()).get().extracting(SitePolygon::getId).isEqualTo(areaId);
            assertThat(corriols.gate()).get().extracting(TrackGate::getId).isEqualTo(gateId);
            assertThat(moia.pullDomainEvents()).hasExactlyElementsOfTypes(
                PaddockChanged.class, TrackAreaChanged.class, GateRestored.class, PerimeterChanged.class);

            // Repetir la mateixa crida no fa res (C§1.2).
            moia.setPerimeter(PERIMETER, false, restore, LATER);
            assertThat(moia.pullDomainEvents()).isEmpty();
        }

        @Test
        @DisplayName("END-89 — recuperar un element que no torna a quedar dins: NOT_RESTORABLE")
        void notRestorable() {
            Venue moia = fullyEquipped();
            SiteElementId gateId = onlyTrack(moia).gate().orElseThrow().getId();
            moia.setPerimeter(rect(500, 500, 2000, 2000), true, List.of(), LATER);

            assertThatThrownBy(() -> moia.setPerimeter(rect(400, 400, 2000, 2000), false,
                    List.of(new RestoreRef(Kind.GATE, gateId)), LATER))
                .isInstanceOf(NotRestorableException.class);
            assertThat(moia.getPerimeter()).isEqualTo(rect(500, 500, 2000, 2000));
        }

        @Test
        @DisplayName("END-89 — recuperar la porta quan mentrestant un pilot n'ha creat una altra: 409 i una sola porta")
        void restoringAGateWhenAnotherExists() {
            Venue moia = fullyEquipped();
            Track corriols = onlyTrack(moia);
            SiteElementId archived = corriols.gate().orElseThrow().getId();
            moia.setPerimeter(rect(500, 500, 2000, 2000), true, List.of(), LATER);
            moia.createRiderGate(corriols.getId(), gate(1000, 1012, 1000), LATER);

            assertThatThrownBy(() -> moia.setPerimeter(PERIMETER, false, List.of(new RestoreRef(Kind.GATE, archived)), LATER))
                .isInstanceOf(GateAlreadyExistsException.class);
            assertThat(corriols.getGates().stream().filter(TrackGate::isActive)).hasSize(1);
            assertThat(moia.getPerimeter()).isEqualTo(rect(500, 500, 2000, 2000));
        }
    }

    /** Moià amb perímetre, paddock, àrea de pista i porta. */
    private static Venue fullyEquipped() {
        Venue moia = moiaVenue();
        Track corriols = onlyTrack(moia);
        moia.setPerimeter(PERIMETER, false, List.of(), NOW);
        moia.setPaddock(PADDOCK, NOW);
        moia.setTrackArea(corriols.getId(), rect(-1500, -1500, 400, 1500), NOW);
        moia.placeGate(corriols.getId(), gate(-6, 6, 0), NOW);
        return moia;
    }

    private static Track onlyTrackOf(Venue venue, Discipline discipline) {
        return venue.activeTracks().stream().filter(t -> t.getDiscipline() == discipline).findFirst().orElseThrow();
    }
}
