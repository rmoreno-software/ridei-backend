package com.ridei.sessions.infrastructure.adapter.in.rest.exception;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Error de l'API. {@code code} només el porten els errors de negoci de C§3 (l'app tria pel
 * {@code code}, mai pel text); sense {@code timestamp}, a diferència de circuits (C§2.6).
 */
public record ApiError(
    int status,
    String error,
    String message,
    List<String> details,
    @JsonInclude(JsonInclude.Include.NON_NULL) String code
) {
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
