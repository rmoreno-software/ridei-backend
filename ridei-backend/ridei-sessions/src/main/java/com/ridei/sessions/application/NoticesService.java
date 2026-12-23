package com.ridei.sessions.application;

import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import org.springframework.transaction.annotation.Transactional;

import com.ridei.sessions.application.port.in.NoticesUseCase;
import com.ridei.sessions.domain.exception.NoticeNotFoundException;
import com.ridei.sessions.domain.model.Notice;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.port.out.NoticeRepositoryPort;

/** C§1.12. */
public class NoticesService implements NoticesUseCase {

    private final NoticeRepositoryPort notices;
    private final Clock clock;

    public NoticesService(NoticeRepositoryPort notices, Clock clock) {
        this.notices = notices;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Notice> unread(RiderId riderId) {
        return notices.findUnreadByRider(riderId).stream().sorted(Comparator.comparing(Notice::createdAt).reversed()).toList();
    }

    @Override
    @Transactional
    public void acknowledge(RiderId riderId, UUID noticeId) {
        Notice notice = notices.findById(noticeId).filter(n -> n.isOwnedBy(riderId)).orElseThrow(NoticeNotFoundException::new);
        if (notice.acknowledgedAt() != null) return;
        notices.save(notice.acknowledged(clock.instant()));
    }
}
