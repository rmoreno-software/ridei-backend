package com.ridei.sessions.application.port.in;

import com.ridei.sessions.application.SessionDetail;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.SessionId;

public interface GetSessionUseCase {
    SessionDetail get(RiderId riderId, SessionId sessionId);
}
