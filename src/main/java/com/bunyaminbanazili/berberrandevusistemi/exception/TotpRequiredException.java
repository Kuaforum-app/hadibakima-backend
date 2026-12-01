package com.bunyaminbanazili.berberrandevusistemi.exception;

public class TotpRequiredException extends RuntimeException {

    public TotpRequiredException(String message) {
        super(message);
    }
}
