package com.ridei.identity.domain.exception;

public class InvalidServiceCredentialsException extends RuntimeException {
    public InvalidServiceCredentialsException(String message) {
        super(message);
    }
}
