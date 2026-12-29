package com.eventalpha.api;

/** The caller's plan does not include the feature. Reported as HTTP 403. */
public class ForbiddenException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public ForbiddenException(String message) {
        super(message);
    }
}
