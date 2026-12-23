package com.ridei.sessions.domain.exception;

/** Recinte, pista o traçat inexistents o incoherents (C§1.10, C§1.14): 422 {@code CATALOG_MISMATCH}. */
public class CatalogMismatchException extends RuntimeException {
    public CatalogMismatchException(String message) {
        super(message);
    }
}
