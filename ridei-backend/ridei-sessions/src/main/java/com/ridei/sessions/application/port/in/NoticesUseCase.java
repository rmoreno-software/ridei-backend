package com.ridei.sessions.application.port.in;

import java.util.List;
import java.util.UUID;

import com.ridei.sessions.domain.model.Notice;
import com.ridei.sessions.domain.model.RiderId;

/** C§1.12: avisos dins de l'app. */
public interface NoticesUseCase {

    /** Els no llegits, el més recent primer. */
    List<Notice> unread(RiderId riderId);

    /** Idempotent: un avís ja llegit no canvia. */
    void acknowledge(RiderId riderId, UUID noticeId);
}
