package com.csu.loop.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

public record ItemAuditRequest(
        @NotEmpty @Size(max = 100) List<@NotNull @Positive Long> itemIds,
        @NotNull Boolean pass,
        @Size(max = 255) String reason
) {}
