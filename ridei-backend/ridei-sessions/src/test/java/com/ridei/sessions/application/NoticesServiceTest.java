package com.ridei.sessions.application;

import static com.ridei.sessions.application.RecordSessionEnduroTest.NOW;
import static com.ridei.sessions.application.RecordSessionEnduroTest.ROGER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.sessions.domain.exception.NoticeNotFoundException;
import com.ridei.sessions.domain.model.Notice;
import com.ridei.sessions.domain.model.NoticeType;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.SessionId;

class NoticesServiceTest {

    ProcessingTestKit.InMemoryNotices notices;
    NoticesService service;

    @BeforeEach
    void setUp() {
        notices = new ProcessingTestKit.InMemoryNotices();
        service = new NoticesService(notices, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    @DisplayName("C§1.12 i END-46 — només els no llegits, el més recent primer; l'ack és idempotent; el d'un altre pilot és 404")
    void unreadAndAcknowledge() {
        Notice old = Notice.of(ROGER, NoticeType.TRACK_CHOICE_NEEDED, List.of(SessionId.newId()), NOW.minus(Duration.ofHours(2)));
        Notice recent = Notice.of(ROGER, NoticeType.VENUE_LOST, List.of(SessionId.newId()), NOW.minus(Duration.ofHours(1)));
        notices.save(old);
        notices.save(recent);

        assertThat(service.unread(ROGER)).extracting(Notice::id).containsExactly(recent.id(), old.id());

        service.acknowledge(ROGER, old.id());
        service.acknowledge(ROGER, old.id());
        assertThat(service.unread(ROGER)).extracting(Notice::id).containsExactly(recent.id());
        assertThat(notices.findById(old.id()).orElseThrow().acknowledgedAt()).isEqualTo(NOW);

        assertThatThrownBy(() -> service.acknowledge(RiderId.of("50000000-0000-4000-8000-0000000000ff"), recent.id()))
            .isInstanceOf(NoticeNotFoundException.class);
        assertThatThrownBy(() -> service.acknowledge(ROGER, UUID.randomUUID())).isInstanceOf(NoticeNotFoundException.class);
    }
}
