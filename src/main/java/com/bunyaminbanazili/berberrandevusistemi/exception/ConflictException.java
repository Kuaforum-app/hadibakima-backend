package com.bunyaminbanazili.berberrandevusistemi.exception;

/** Çakışma, örn. saat dolu (409) */
public class ConflictException extends RuntimeException {
    public ConflictException(String message) {
        super(message);
    }
}
