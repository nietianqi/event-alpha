package com.eventalpha.api;

/** The data changed after the caller loaded it. Reported as HTTP 409. */
public class ConflictException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public ConflictException(String message) {
        super(message);
    }
}
