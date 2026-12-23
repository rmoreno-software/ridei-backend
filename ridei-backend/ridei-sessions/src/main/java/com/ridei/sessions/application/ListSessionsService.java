package com.ridei.sessions.application;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.transaction.annotation.Transactional;

import com.ridei.sessions.application.port.in.GetSessionUseCase;
import com.ridei.sessions.application.port.in.ListSessionsUseCase;
import com.ridei.sessions.domain.model.Continuation;
import com.ridei.sessions.domain.model.GateDiscard;
import com.ridei.sessions.domain.model.GateProposal;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.port.out.GateDiscardRepositoryPort;
import com.ridei.sessions.domain.port.out.SessionRepositoryPort;
import com.ridei.sessions.domain.port.out.TelemetryRepositoryPort;
import com.ridei.sessions.domain.service.PersonalRecords;

/** Historial de sesiones (home) y detalle de una, marcando las que tienen el récord personal. */
public class ListSessionsService implements ListSessionsUseCase, GetSessionUseCase {

    private final SessionRepositoryPort sessionRepository;
    private final TelemetryRepositoryPort telemetryRepository;
    /** {@code null}: sense descarts (tests anteriors a sesiones-enduro). */
    private final GateDiscardRepositoryPort gateDiscards;

    public ListSessionsService(
        SessionRepositoryPort sessionRepository, TelemetryRepositoryPort telemetryRepository, GateDiscardRepositoryPort gateDiscards
    ) {
        this.sessionRepository = sessionRepository;
        this.telemetryRepository = telemetryRepository;
        this.gateDiscards = gateDiscards;
    }

    public ListSessionsService(SessionRepositoryPort sessionRepository, TelemetryRepositoryPort telemetryRepository) {
        this(sessionRepository, telemetryRepository, null);
    }

    @Override
    @Transactional(readOnly = true)
    public List<SessionSummary> list(ListSessionsQuery query) {
        List<Session> all = sessionRepository.findByRider(query.riderId());
        Map<PersonalRecords.Key, SessionId> recordHolders = recordHolders(all);
        return all.stream()
            .filter(s -> query.motorbikeId() == null || s.motorbike().motorbikeId().equals(query.motorbikeId()))
            .filter(s -> query.layoutId() == null
                || (s.association().layout() != null && s.association().layout().id().equals(query.layoutId())))
            .filter(s -> query.trackId() == null || (s.association().track() != null && s.association().track().id().equals(query.trackId())))
            .filter(s -> query.categoryGroup() == null || query.categoryGroup().equalsIgnoreCase(s.motorbike().categoryGroup()))
            .map(s -> new SessionSummary(s, isHolder(s, recordHolders), visible(s.continuation(), idsOf(all))))
            .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public SessionDetail get(RiderId riderId, SessionId sessionId) {
        Session session = OwnedSessions.require(sessionRepository, riderId, sessionId);
        List<Session> mine = sessionRepository.findByRider(riderId);
        boolean holder = isHolder(session, recordHolders(mine));
        return new SessionDetail(session, holder, telemetryRepository.existsBySessionId(session.id()), discardedBy(riderId, session),
            visible(session.continuation(), idsOf(mine)));
    }

    /**
     * Només els enllaços a sessions que existeixen i són del pilot (C§1.8). L'id que diu
     * {@code continuesSessionId} es desa encara que no existeixi (R63: l'anterior pot arribar més
     * tard), però no es mostra fins que el mateix pilot la puja: si no, la resposta diria si un id
     * aliè existeix (C§1.7).
     */
    private static Continuation visible(Continuation links, Set<SessionId> mine) {
        SessionId previous = links.previousSessionId() != null && mine.contains(links.previousSessionId()) ? links.previousSessionId() : null;
        SessionId next = links.nextSessionId() != null && mine.contains(links.nextSessionId()) ? links.nextSessionId() : null;
        return new Continuation(previous, next);
    }

    private static Set<SessionId> idsOf(List<Session> sessions) {
        return sessions.stream().map(Session::id).collect(Collectors.toSet());
    }

    /** La proposta de la sessió és una de les que el pilot ha descartat (C§1.8). */
    private boolean discardedBy(RiderId riderId, Session session) {
        GateProposal proposal = session.processing().gateProposal();
        if (gateDiscards == null || proposal == null || session.association().track() == null) return false;
        String key = GateDiscard.key(proposal.left(), proposal.right());
        return gateDiscards.findByTrackAndRider(session.association().track().id(), riderId).stream()
            .anyMatch(d -> d.proposalKey().equals(key));
    }

    private static boolean isHolder(Session session, Map<PersonalRecords.Key, SessionId> holders) {
        PersonalRecords.Key key = PersonalRecords.Key.of(session);
        return key != null && session.id().equals(holders.get(key));
    }

    private static Map<PersonalRecords.Key, SessionId> recordHolders(List<Session> sessions) {
        return PersonalRecords.gpsRecordHolders(sessions);
    }
}
