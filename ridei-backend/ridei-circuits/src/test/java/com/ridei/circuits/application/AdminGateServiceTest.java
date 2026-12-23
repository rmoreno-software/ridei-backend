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

import com.ridei.circuits.domain.exception.GateAlreadyExistsException;
import com.ridei.circuits.domain.exception.GateNotFoundException;
import com.ridei.circuits.domain.exception.GateProposalsDisabledException;
import com.ridei.circuits.domain.model.CatalogChange;
import com.ridei.circuits.domain.model.CatalogChangeType;
import com.ridei.circuits.domain.model.GateStatus;
import com.ridei.circuits.domain.model.Track;
import com.ridei.circuits.domain.model.TrackGate;
import com.ridei.circuits.domain.model.Venue;

/** Porta de l'administrador (C§1.2) i del pilot (C§1.6), amb les entrades del registre (C§1.4). */
class AdminGateServiceTest {

    private final InMemoryVenueRepository repository = new InMemoryVenueRepository();
    private final RecordingEventPublisher events = new RecordingEventPublisher();
    private final InMemoryCatalogChangeLog changeLog = new InMemoryCatalogChangeLog();
    private final Clock clock = Clock.fixed(NOW.plusSeconds(60), ZoneOffset.UTC);
    private final AdminGateService admin = new AdminGateService(repository, events, changeLog, clock);
    private final CreateRiderGateService rider = new CreateRiderGateService(repository, events, changeLog, clock);

    private Venue moia;
    private Track corriols;

    @BeforeEach
    void setUp() {
        moia = repository.given(moiaVenue());
        corriols = onlyTrack(moia);
    }

    @Test
    @DisplayName("END-11 — la porta d'un pilot queda PENDING_REVIEW i deixa GATE_CREATED amb el recinte i la pista")
    void riderGateIsPending() {
        Venue saved = rider.createRiderGate(new CreateRiderGateCommand(moia.getId(), corriols.getId(), gate(0, 12, 0)));

        assertThat(onlyTrack(saved).gate()).map(TrackGate::getStatus).contains(GateStatus.PENDING_REVIEW);
        assertThat(changeLog.entries).singleElement().satisfies(entry -> {
            CatalogChange change = entry.change();
            assertThat(change.type()).isEqualTo(CatalogChangeType.GATE_CREATED);
            assertThat(change.venueId()).isEqualTo(moia.getId());
            assertThat(change.trackId()).isEqualTo(corriols.getId());
            assertThat(change.targetVenueId()).isNull();
        });
    }

    @Test
    @DisplayName("END-45 — la segona porta d'un pilot: GATE_ALREADY_EXISTS, sense cap entrada nova")
    void secondRiderGateIsRejected() {
        rider.createRiderGate(new CreateRiderGateCommand(moia.getId(), corriols.getId(), gate(0, 12, 0)));

        assertThatThrownBy(() -> rider.createRiderGate(new CreateRiderGateCommand(moia.getId(), corriols.getId(), gate(0, 12, 50))))
            .isInstanceOf(GateAlreadyExistsException.class);
        assertThat(changeLog.types()).containsExactly(CatalogChangeType.GATE_CREATED);
    }

    @Test
    @DisplayName("END-12 — validar deixa GATE_VERIFIED (sense reprocessar); moure i girar deixen GATE_MOVED i GATE_FLIPPED")
    void verifyMoveAndFlip() {
        rider.createRiderGate(new CreateRiderGateCommand(moia.getId(), corriols.getId(), gate(0, 12, 0)));

        admin.verifyGate(moia.getId(), corriols.getId());
        admin.verifyGate(moia.getId(), corriols.getId());
        admin.placeGate(new PlaceGateCommand(moia.getId(), corriols.getId(), gate(0, 12, 20)));
        admin.placeGate(new PlaceGateCommand(moia.getId(), corriols.getId(), gate(0, 12, 20)));
        admin.flipGate(moia.getId(), corriols.getId());

        assertThat(changeLog.types()).containsExactly(CatalogChangeType.GATE_CREATED, CatalogChangeType.GATE_VERIFIED,
            CatalogChangeType.GATE_MOVED, CatalogChangeType.GATE_FLIPPED);
    }

    @Test
    @DisplayName("END-87 — esborrar amb \"No proposar-ne cap més\" deixa GATE_DELETED i GATE_PROPOSALS_CHANGED; cap pilot en pot crear; l'administrador sí")
    void deleteWithDisableProposals() {
        rider.createRiderGate(new CreateRiderGateCommand(moia.getId(), corriols.getId(), gate(0, 12, 0)));

        admin.deleteGate(new DeleteGateCommand(moia.getId(), corriols.getId(), true));

        assertThat(corriols.isGateProposalsDisabled()).isTrue();
        assertThatThrownBy(() -> rider.createRiderGate(new CreateRiderGateCommand(moia.getId(), corriols.getId(), gate(0, 12, 0))))
            .isInstanceOf(GateProposalsDisabledException.class);
        admin.placeGate(new PlaceGateCommand(moia.getId(), corriols.getId(), gate(0, 12, 0)));
        assertThat(corriols.isGateProposalsDisabled()).isFalse();
        assertThat(changeLog.types()).containsExactly(CatalogChangeType.GATE_CREATED, CatalogChangeType.GATE_DELETED,
            CatalogChangeType.GATE_PROPOSALS_CHANGED, CatalogChangeType.GATE_CREATED, CatalogChangeType.GATE_PROPOSALS_CHANGED);
    }

    @Test
    @DisplayName("END-53 — esborrar una porta que ja no hi és: GATE_NOT_FOUND")
    void deleteMissingGate() {
        assertThatThrownBy(() -> admin.deleteGate(new DeleteGateCommand(moia.getId(), corriols.getId(), false)))
            .isInstanceOf(GateNotFoundException.class);
        assertThat(changeLog.entries).isEmpty();
    }

    @Test
    @DisplayName("I14 i C§1.2 gate-proposals — activar i desactivar les propostes deixa GATE_PROPOSALS_CHANGED; repetir-ho no en deixa cap més")
    void toggleProposals() {
        admin.setGateProposals(new SetGateProposalsCommand(moia.getId(), corriols.getId(), true));
        admin.setGateProposals(new SetGateProposalsCommand(moia.getId(), corriols.getId(), true));
        admin.setGateProposals(new SetGateProposalsCommand(moia.getId(), corriols.getId(), false));

        assertThat(changeLog.types()).containsExactly(CatalogChangeType.GATE_PROPOSALS_CHANGED, CatalogChangeType.GATE_PROPOSALS_CHANGED);
        assertThat(List.of(changeLog.locks)).containsExactly(3);
    }
}
