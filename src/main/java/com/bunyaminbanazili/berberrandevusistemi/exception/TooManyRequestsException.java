package com.bunyaminbanazili.berberrandevusistemi.exception;

/** 429: kısa sürede tekrar deneme (örn. yeni kod isteği). */
public class TooManyRequestsException extends RuntimeException {
    private final Long retryAfterSeconds;

    public TooManyRequestsException(String message) {
        super(message);
        this.retryAfterSeconds = null;
    }

    public TooManyRequestsException(String message, long retryAfterSeconds) {
        super(message);
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public Long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}
