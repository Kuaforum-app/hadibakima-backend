package com.bunyaminbanazili.berberrandevusistemi.response;

import java.util.List;

public record CustomerDetailResponse(
        CustomerDirectoryItemResponse summary,
        List<String> favoriteServices,
        List<AppointmentResponse> appointments
) {}
