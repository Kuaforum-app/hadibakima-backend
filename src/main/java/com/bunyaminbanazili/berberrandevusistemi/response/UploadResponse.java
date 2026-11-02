package com.bunyaminbanazili.berberrandevusistemi.response;

/** type: IMAGE veya VIDEO. Dönen url profil/galeri alanlarına yazılarak kullanılır. */
public record UploadResponse(String url, String type) {
}
