package com.bunyaminbanazili.berberrandevusistemi.request;

import jakarta.validation.constraints.NotNull;

import java.util.List;

public record UpdateMyServicesRequest(@NotNull List<Long> serviceIds) {
}
