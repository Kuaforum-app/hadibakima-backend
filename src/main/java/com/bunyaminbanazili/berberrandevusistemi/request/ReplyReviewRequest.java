package com.bunyaminbanazili.berberrandevusistemi.request;

import jakarta.validation.constraints.Size;

public record ReplyReviewRequest(
        @Size(max = 500, message = "Yanıt en fazla 500 karakter olabilir")
        String reply
) {}
