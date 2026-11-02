package com.bunyaminbanazili.berberrandevusistemi.notification;

import java.util.List;
import java.util.Map;

/** Bir veya daha fazla cihaza gidecek tek bildirim. data alanı uygulamada tıklanınca açılacak ekranı belirler. */
public record PushMessage(List<String> tokens, String title, String body, Map<String, String> data) {
}
