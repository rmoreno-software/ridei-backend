package com.ridei.circuits.domain.model;

import static com.ridei.circuits.domain.model.CatalogFixtures.NOW;
import static com.ridei.circuits.domain.model.CatalogFixtures.alcarras;
import static com.ridei.circuits.domain.model.CatalogFixtures.gate;
import static com.ridei.circuits.domain.model.CatalogFixtures.moiaVenue;
import static com.ridei.circuits.domain.model.CatalogFixtures.onlyTrack;
import static com.ridei.circuits.domain.model.CatalogFixtures.rect;
import static com.ridei.circuits.domain.model.CatalogFixtures.layout;
import static com.ridei.circuits.domain.model.CatalogFixtures.track;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.circuits.domain.exception.GateAlreadyExistsException;
import com.ridei.circuits.domain.exception.GateNotFoundException;
import com.ridei.circuits.domain.exception.GateProposalsDisabledException;
import com.ridei.circuits.domain.exception.NotATrailNetworkException;
import com.ridei.circuits.domain.exception.OutsidePerimeterException;
import com.ridei.circuits.domain.exception.TrailNetworkHasNoLayoutsException;

/** Tipus de pista i porta d'una pista TRAIL_NETWORK (R1–R3, R6, R58–R60). */
class TrackGateTest {

    private static final Instant LATER = NOW.plusSeconds(60);

    @Test
    @DisplayName("END-12 — validar: VERIFIED sense entrada de reprocessament; moure i girar: VERIFIED amb entrada")
    void adminVerifiesMovesAndFlips() {
        Venue moia = moiaVenue();
        Track corriols = onlyTrack(moia);
        moia.createRiderGate(corriols.getId(), gate(-6, 6, 0), LATER);
        moia.pullDomainEvents();

        moia.verifyGate(corriols.getId(), LATER);
        assertThat(corriols.gate().orElseThrow().getStatus()).isEqualTo(GateStatus.VERIFIED);
        assertThat(changeTypes(moia)).containsExactly(CatalogChangeType.GATE_VERIFIED);

        moia.placeGate(corriols.getId(), gate(-6, 6, 30), LATER);
        assertThat(changeTypes(moia)).containsExactly(CatalogChangeType.GATE_MOVED);

        GateLine before = corriols.gate().orElseThrow().getLine();
        moia.flipGate(corriols.getId(), LATER);
        assertThat(corriols.gate().orElseThrow().getLine()).isEqualTo(before.flipped());
        assertThat(corriols.gate().orElseThrow().getStatus()).isEqualTo(GateStatus.VERIFIED);
        assertThat(changeTypes(moia)).containsExactly(CatalogChangeType.GATE_FLIPPED);

        // PUT amb la mateixa línia i verify d'una porta verificada: idempotents.
        moia.placeGate(corriols.getId(), corriols.gate().orElseThrow().getLine(), LATER);
        moia.verifyGate(corriols.getId(), LATER);
        assertThat(moia.pullDomainEvents()).isEmpty();
    }

    @Test
    @DisplayName("END-45 — una pista amb porta no en pot tenir una segona: GATE_ALREADY_EXISTS")
    void onlyOneGate() {
        Venue moia = moiaVenue();
        Track corriols = onlyTrack(moia);
        moia.createRiderGate(corriols.getId(), gate(-6, 6, 0), LATER);

        assertThatThrownBy(() -> moia.createRiderGate(corriols.getId(), gate(-6, 6, 40), LATER))
            .isInstanceOf(GateAlreadyExistsException.class);
        assertThat(corriols.getGates()).hasSize(1);
        assertThat(corriols.gate().orElseThrow().getStatus()).isEqualTo(GateStatus.PENDING_REVIEW);
    }

    @Test
    @DisplayName("END-87 a — esborrada amb \"No proposar-ne cap més\": cap pilot en pot crear; l'administrador sí, i la marca desapareix")
    void proposalsDisabled() {
        Venue moia = moiaVenue();
        Track corriols = onlyTrack(moia);
        moia.placeGate(corriols.getId(), gate(-6, 6, 0), LATER);
        moia.pullDomainEvents();

        moia.deleteGate(corriols.getId(), true, LATER);
        assertThat(changeTypes(moia)).containsExactly(CatalogChangeType.GATE_DELETED, CatalogChangeType.GATE_PROPOSALS_CHANGED);
        assertThat(corriols.gate()).isEmpty();
        assertThat(corriols.getGates()).isEmpty();
        assertThat(corriols.isGateProposalsDisabled()).isTrue();
        assertThatThrownBy(() -> moia.createRiderGate(corriols.getId(), gate(-6, 6, 0), LATER))
            .isInstanceOf(GateProposalsDisabledException.class);

        moia.placeGate(corriols.getId(), gate(-6, 6, 0), LATER);
        assertThat(corriols.isGateProposalsDisabled()).isFalse();
        assertThat(changeTypes(moia)).containsExactly(CatalogChangeType.GATE_CREATED, CatalogChangeType.GATE_PROPOSALS_CHANGED);
    }

    @Test
    @DisplayName("END-53 — esborrar una porta que no existeix: GATE_NOT_FOUND")
    void deletingAMissingGate() {
        Venue moia = moiaVenue();

        assertThatThrownBy(() -> moia.deleteGate(onlyTrack(moia).getId(), false, LATER)).isInstanceOf(GateNotFoundException.class);
        assertThatThrownBy(() -> moia.verifyGate(onlyTrack(moia).getId(), LATER)).isInstanceOf(GateNotFoundException.class);
        assertThatThrownBy(() -> moia.flipGate(onlyTrack(moia).getId(), LATER)).isInstanceOf(GateNotFoundException.class);
    }

    @Test
    @DisplayName("END-12 — les accions de porta en un circuit tancat: NOT_A_TRAIL_NETWORK")
    void closedCircuitsHaveNoGate() {
        Venue venue = alcarras();

        assertThatThrownBy(() -> venue.placeGate(onlyTrack(venue).getId(), gate(-6, 6, 0), LATER))
            .isInstanceOf(NotATrailNetworkException.class);
        assertThatThrownBy(() -> venue.setGateProposalsDisabled(onlyTrack(venue).getId(), true, LATER))
            .isInstanceOf(NotATrailNetworkException.class);
    }

    @Test
    @DisplayName("END-14 — amb perímetre, una porta que en surt: OUTSIDE_PERIMETER")
    void gateOutsideThePerimeter() {
        Venue moia = moiaVenue();
        moia.setPerimeter(rect(-100, -100, 100, 100), false, java.util.List.of(), LATER);

        assertThatThrownBy(() -> moia.placeGate(onlyTrack(moia).getId(), gate(95, 105, 0), LATER))
            .isInstanceOf(OutsidePerimeterException.class);
    }

    private static java.util.List<CatalogChangeType> changeTypes(Venue venue) {
        return venue.pullDomainEvents().stream().map(CatalogChange::from)
            .flatMap(java.util.Optional::stream).map(CatalogChange::type).toList();
    }

    @Test
    @DisplayName("END-15 — afegir un traçat a una pista TRAIL_NETWORK dona TRAIL_NETWORK_HAS_NO_LAYOUTS")
    void trailNetworkHasNoLayouts() {
        Venue venue = alcarras();
        Track enduro = venue.addTrack(track(Discipline.ENDURO, "Corriols"), LATER);

        assertThatThrownBy(() -> venue.addLayout(enduro.getId(), layout("Bucle", 3000, null, Direction.CLOCKWISE), LATER))
            .isInstanceOf(TrailNetworkHasNoLayoutsException.class);
        assertThat(venue.track(enduro.getId()).activeLayouts()).isEmpty();
    }
}
