package com.ridei.sessions.application;

import java.time.Clock;

import org.springframework.transaction.annotation.Transactional;

import com.ridei.sessions.application.port.in.GateProposalUseCase;
import com.ridei.sessions.domain.exception.NoGateProposalException;
import com.ridei.sessions.domain.exception.NotATrailNetworkException;
import com.ridei.sessions.domain.exception.SessionNotFoundException;
import com.ridei.sessions.domain.model.Gate;
import com.ridei.sessions.domain.model.GateDiscard;
import com.ridei.sessions.domain.model.GateProposal;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.model.TrackRef;
import com.ridei.sessions.domain.model.TrackType;
import com.ridei.sessions.domain.model.GateDiscardReason;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.port.out.GateDiscardRepositoryPort;
import com.ridei.sessions.domain.port.out.GateWriterPort;
import com.ridei.sessions.domain.port.out.SessionRepositoryPort;

/** C§1.9: confirmar (R8) o descartar (R57, R58) la proposta de porta. */
public class GateProposalService implements GateProposalUseCase {

    private final SessionRepositoryPort sessions;
    private final GateDiscardRepositoryPort gateDiscards;
    private final GateWriterPort gateWriter;
    private final TrackReprocessor reprocessor;
    private final Clock clock;

    public GateProposalService(
        SessionRepositoryPort sessions, GateDiscardRepositoryPort gateDiscards, GateWriterPort gateWriter, TrackReprocessor reprocessor, Clock clock
    ) {
        this.sessions = sessions;
        this.gateDiscards = gateDiscards;
        this.gateWriter = gateWriter;
        this.reprocessor = reprocessor;
        this.clock = clock;
    }

    @Override
    @Transactional
    public Session confirm(RiderId riderId, SessionId sessionId, Gate movedLine) {
        Session session = ownedNetworkSession(sessions, riderId, sessionId);
        GateProposal proposal = proposalOf(session);
        Gate line = movedLine != null ? movedLine : Gate.of(proposal.left(), proposal.right());
        TrackId track = session.association().track().id();
        gateWriter.createRiderGate(session.association().venue().id(), track, line);
        reprocessor.reprocessTrack(track);
        return sessions.findById(sessionId).orElse(session);
    }

    @Override
    @Transactional
    public Session discard(RiderId riderId, SessionId sessionId, GateDiscardReason reason) {
        if (reason == null) throw new IllegalArgumentException("A discard reason is required");
        Session session = ownedNetworkSession(sessions, riderId, sessionId);
        GateProposal proposal = proposalOf(session);
        // Idempotent: un segon descart amb el mateix motiu no compta dues vegades (C§1.9).
        gateDiscards.save(new GateDiscard(session.association().track().id(), riderId, proposal.left(), proposal.right(), reason,
            clock.instant()));
        return session;
    }

    /** Sessió del pilot d'una pista {@code TRAIL_NETWORK} (C§1.9): 404 si no és seva, 422 si no és de xarxa. */
    static Session ownedNetworkSession(SessionRepositoryPort sessions, RiderId riderId, SessionId sessionId) {
        Session session = sessions.findById(sessionId).filter(s -> s.isOwnedBy(riderId)).orElseThrow(SessionNotFoundException::new);
        TrackRef track = session.association().track();
        if (track == null || track.type() != TrackType.TRAIL_NETWORK) throw new NotATrailNetworkException();
        return session;
    }

    private static GateProposal proposalOf(Session session) {
        GateProposal proposal = session.processing().gateProposal();
        if (proposal == null) throw new NoGateProposalException();
        return proposal;
    }
}
