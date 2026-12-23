package com.ridei.identity.application;

/** {@code expiresIn} en segons. */
public record ServiceToken(String accessToken, long expiresIn) {
}
