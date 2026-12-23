package com.ridei.identity.infrastructure.adapter.in.rest;

/** {@code expiresIn} en segons (C§1.5). */
public record ServiceTokenResponseDTO(String accessToken, long expiresIn) {
}
