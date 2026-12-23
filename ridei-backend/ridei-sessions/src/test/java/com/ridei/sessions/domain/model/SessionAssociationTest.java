package com.ridei.sessions.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SessionAssociationTest {

    private static final VenueRef MOIA = new VenueRef(VenueId.of(UUID.randomUUID().toString()), "Moià");
    private static final VenueRef OTHER = new VenueRef(VenueId.of(UUID.randomUUID().toString()), "Altre");
    private static final TrackRef CORRIOLS = new TrackRef(TrackId.of(UUID.randomUUID().toString()), "Corriols", "ENDURO", TrackType.TRAIL_NETWORK);
    private static final AssociatedLayout LAYOUT = new AssociatedLayout(LayoutId.of(UUID.randomUUID().toString()), "Llarg", true);

    @Test
    @DisplayName("R89 — fixar el traçat fixa també la pista i el recinte")
    void fixingLayoutFixesEverythingAbove() {
        SessionAssociation association = SessionAssociation.fixedLayout(MOIA, CORRIOLS, LAYOUT);

        assertThat(association.isFixed(FixedLevel.VENUE)).isTrue();
        assertThat(association.isFixed(FixedLevel.TRACK)).isTrue();
        assertThat(association.isFixed(FixedLevel.LAYOUT)).isTrue();
    }

    @Test
    @DisplayName("R89 — fixar la pista fixa el recinte però no el traçat, que continua automàtic")
    void fixingTrackLeavesLayoutAutomatic() {
        SessionAssociation association = new SessionAssociation(
            AssociationStatus.ASSOCIATED, FixedLevel.TRACK, MOIA, CORRIOLS, null, List.of(), null);

        assertThat(association.isFixed(FixedLevel.VENUE)).isTrue();
        assertThat(association.isFixed(FixedLevel.LAYOUT)).isFalse();
    }

    @Test
    @DisplayName("R89 — un nivell fixat ha de tenir el seu element")
    void fixedLevelNeedsItsElement() {
        assertThatThrownBy(() -> new SessionAssociation(
            AssociationStatus.PENDING_TRACK, FixedLevel.TRACK, MOIA, null, null, List.of(), null))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("R89 — \"No és de cap recinte\" queda fixat sense recinte")
    void noVenueCanBeFixed() {
        SessionAssociation association = SessionAssociation.fixedNoVenue();

        assertThat(association.status()).isEqualTo(AssociationStatus.NO_VENUE);
        assertThat(association.isFixed(FixedLevel.VENUE)).isTrue();
        assertThat(association.venue()).isNull();
    }

    @Test
    @DisplayName("R89 — sense fixar, l'associació és automàtica a tots els nivells")
    void automaticAssociationFixesNothing() {
        SessionAssociation association = new SessionAssociation(
            AssociationStatus.VENUE_TIE, FixedLevel.NONE, null, null, null, List.of(MOIA, OTHER), null);

        assertThat(association.isFixed(FixedLevel.VENUE)).isFalse();
        assertThat(association.candidates()).containsExactly(MOIA, OTHER);
    }
}
