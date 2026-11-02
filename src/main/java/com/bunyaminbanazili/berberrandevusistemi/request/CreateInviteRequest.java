package com.bunyaminbanazili.berberrandevusistemi.request;

import jakarta.validation.constraints.Size;

/** Davet oluştururken isteğe bağlı: davet edilen berberin adı (katılım formunda hazır gelir). */
public record CreateInviteRequest(@Size(max = 80) String fullName) {
}
