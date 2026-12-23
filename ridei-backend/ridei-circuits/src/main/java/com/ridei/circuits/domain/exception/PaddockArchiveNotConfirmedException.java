package com.ridei.circuits.domain.exception;

/** 409 PADDOCK_ARCHIVE_NOT_CONFIRMED: el perímetre nou arxivaria el paddock (R85). */
public class PaddockArchiveNotConfirmedException extends RuntimeException {
    public PaddockArchiveNotConfirmedException() {
        super("The new perimeter leaves the paddock outside: confirm its archiving with confirmPaddockArchive");
    }
}
