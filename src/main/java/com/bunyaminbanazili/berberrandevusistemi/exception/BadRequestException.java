package com.bunyaminbanazili.berberrandevusistemi.exception;

/** Geçersiz istek (400) */
public class BadRequestException extends RuntimeException {
    public BadRequestException(String message) {
        super(message);
    }
}
