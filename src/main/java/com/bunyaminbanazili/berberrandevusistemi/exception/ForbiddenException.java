package com.bunyaminbanazili.berberrandevusistemi.exception;

/** Yetki yok veya abonelik pasif (403) */
public class ForbiddenException extends RuntimeException {
    public ForbiddenException(String message) {
        super(message);
    }
}
