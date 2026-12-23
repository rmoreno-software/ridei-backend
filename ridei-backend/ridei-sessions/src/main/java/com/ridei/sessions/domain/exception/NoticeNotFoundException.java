package com.ridei.sessions.domain.exception;

/** L'avís no existeix o és d'un altre pilot (C§1.12): 404. */
public class NoticeNotFoundException extends RuntimeException {
    public NoticeNotFoundException() {
        super("Notice not found");
    }
}
