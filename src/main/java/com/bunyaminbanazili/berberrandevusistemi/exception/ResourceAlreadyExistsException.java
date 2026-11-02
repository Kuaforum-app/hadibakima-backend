package com.bunyaminbanazili.berberrandevusistemi.exception;

/** Kayıt zaten var (409) */
public class ResourceAlreadyExistsException extends RuntimeException {
    public ResourceAlreadyExistsException(String message) {
        super(message);
    }
}
