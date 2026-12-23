package com.ridei.sessions.domain.port.out;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ridei.sessions.domain.model.LayoutId;
import com.ridei.sessions.domain.model.Notice;
import com.ridei.sessions.domain.model.RiderId;

/** Avisos al pilot (C§1.12). */
public interface NoticeRepositoryPort {

    void save(Notice notice);

    Optional<Notice> findById(UUID id);

    /** Els no llegits, el més recent primer. */
    List<Notice> findUnreadByRider(RiderId riderId);

    /** L'avís {@code LAYOUTS_AVAILABLE} d'aquest traçat per al pilot, si ja n'hi ha (R93). */
    Optional<Notice> findLayoutsAvailable(RiderId riderId, LayoutId layoutId);
}
