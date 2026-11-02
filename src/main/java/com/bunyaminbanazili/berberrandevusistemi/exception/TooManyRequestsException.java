package com.bunyaminbanazili.berberrandevusistemi.exception;

/** 429: kısa sürede tekrar deneme (örn. yeni kod isteği). */
public class TooManyRequestsException extends RuntimeException {
    public TooManyRequestsException(String message) {
        super(message);
    }
}
