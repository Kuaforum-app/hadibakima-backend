package com.bunyaminbanazili.berberrandevusistemi.exception;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Map;

/**
 * Tüm hatalar bu biçimde döner:
 * {"code":409,"message":"Seçilen saat artık müsait değil","fieldErrors":null}
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiErrorResponse(int code, String message, Map<String, String> fieldErrors) {

    public ApiErrorResponse(int code, String message) {
        this(code, message, null);
    }
}
