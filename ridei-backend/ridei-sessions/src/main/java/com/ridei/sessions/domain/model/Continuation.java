package com.ridei.sessions.domain.model;

/** Sessions enllaçades pel límit de 6 h (R63), sempre del mateix pilot. Ids nul·lables. */
public record Continuation(SessionId previousSessionId, SessionId nextSessionId) {

    public static final Continuation NONE = new Continuation(null, null);
}
