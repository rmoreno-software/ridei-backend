package com.ridei.circuits.domain.exception;

/** 422 NOT_RESTORABLE: es demana recuperar un element que no torna a quedar dins (R85). */
public class NotRestorableException extends RuntimeException {
    public NotRestorableException(String message) {
        super(message);
    }
}
