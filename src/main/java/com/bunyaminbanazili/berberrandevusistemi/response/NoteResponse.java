package com.bunyaminbanazili.berberrandevusistemi.response;

import com.bunyaminbanazili.berberrandevusistemi.entity.BusinessNote;
import java.time.LocalDateTime;

public record NoteResponse(
        Long id,
        String text,
        String createdBy,
        LocalDateTime createdAt
) {
    public static NoteResponse from(BusinessNote n) {
        return new NoteResponse(n.getId(), n.getText(), n.getCreatedBy(), n.getCreatedAt());
    }
}
