package com.ridei.sessions.application;

import java.util.List;

import org.springframework.transaction.annotation.Transactional;

import com.ridei.sessions.application.port.in.BackfillTrackRefsUseCase;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.SessionAssociation;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.SiteVenue.SiteTrack;
import com.ridei.sessions.domain.port.out.SessionRepositoryPort;
import com.ridei.sessions.domain.port.out.SiteCatalogPort;

/** D10, amb el token de servei. Idempotent. */
public class BackfillTrackRefsService implements BackfillTrackRefsUseCase {

    private final SessionRepositoryPort sessions;
    private final SiteCatalogPort serviceCatalog;

    public BackfillTrackRefsService(SessionRepositoryPort sessions, SiteCatalogPort serviceCatalog) {
        this.sessions = sessions;
        this.serviceCatalog = serviceCatalog;
    }

    @Override
    @Transactional(readOnly = true)
    public List<SessionId> pending() {
        return sessions.findLackingTrackRef();
    }

    @Override
    @Transactional
    public boolean backfill(SessionId sessionId) {
        Session session = sessions.findById(sessionId).orElse(null);
        if (session == null) return false;
        SessionAssociation current = session.association();
        if (current.track() != null || current.layout() == null || current.venue() == null) return false;
        SiteTrack track = serviceCatalog.findSite(current.venue().id()).flatMap(v -> v.trackOfLayout(current.layout().id())).orElse(null);
        if (track == null) return false;
        // Només la pista: el perfil desat (CIRCUIT) es queda fins que es recalculi (I2).
        session.reassociate(new SessionAssociation(current.status(), current.fixedLevel(), current.venue(), track.ref(), current.layout(),
            current.candidates(), current.suggestedPin()));
        sessions.save(session);
        return true;
    }
}
