package com.bunyaminbanazili.berberrandevusistemi.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record MediaTagRequest(
        @NotBlank @Size(max = 500) String url,
        Long serviceId,
        @Size(max = 80) String caption
) {}
