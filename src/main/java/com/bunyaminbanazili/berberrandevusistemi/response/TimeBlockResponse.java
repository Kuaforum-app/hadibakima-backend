package com.bunyaminbanazili.berberrandevusistemi.response;

import java.time.LocalDateTime;

public record TimeBlockResponse(Long id, Long staffId, String staffName,
                                LocalDateTime startTime, LocalDateTime endTime, String reason) {
}
