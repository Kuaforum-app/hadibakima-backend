package com.bunyaminbanazili.berberrandevusistemi.notification;

import java.util.Set;

/** Bildirimi fiilen gönderen taraf. Dönen küme: artık geçersiz olan (uygulaması silinmiş) cihaz anahtarları. */
public interface PushGateway {
    Set<String> send(PushMessage message);
}
