package com.bunyaminbanazili.berberrandevusistemi.exception;

/** Kayıt bulunamadı (404) */
public class ResourceNotFoundException extends RuntimeException {
    public ResourceNotFoundException(String message) {
        super(message);
    }
}
