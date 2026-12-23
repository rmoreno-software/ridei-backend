package com.ridei.circuits.infrastructure.adapter.in.rest.exception;

import java.time.Instant;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;

import lombok.Getter;

/**
 * Mismo formato que el {@code ApiError} de ridei-identity (incluye {@code timestamp}), más un
 * {@code code} opcional legible por máquina (C§2.6): solo lo llevan los errores de negocio de
 * C§3 y los 409; si no hay, no se serializa.
 */
@Getter
public class ApiError {

    private final int status;
    private final String error;
    private final String message;
    private final List<String> details;

    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private final Instant timestamp;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private final String code;

    public ApiError(int status, String error, String message, List<String> details, String code) {
        this.status = status;
        this.error = error;
        this.message = message;
        this.details = details;
        this.timestamp = Instant.now();
        this.code = code;
    }

    public ApiError(int status, String error, String message, List<String> details) {
        this(status, error, message, details, null);
    }

    public ApiError(int status, String error, String message) {
        this(status, error, message, List.of(), null);
    }

    public static ApiError withCode(int status, String error, String code, String message) {
        return new ApiError(status, error, message, List.of(), code);
    }
}
