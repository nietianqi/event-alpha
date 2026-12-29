package com.eventalpha.api;

/** The caller is not signed in or the credential is wrong. Reported as HTTP 401. */
public class UnauthorizedException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public UnauthorizedException(String message) {
        super(message);
    }
}
