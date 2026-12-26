package com.csu.loop.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

public final class CreditModerationRequests {
    private CreditModerationRequests() {}

    public record Appeal(@NotNull @Positive Long creditLogId, @NotBlank @Size(max = 500) String reason) {}

    public record Review(@NotNull @Positive Long orderId, @NotNull @Min(1) @Max(5) Integer score,
                         @Size(max = 500) String content, @Size(max = 10) List<@NotBlank @Size(max = 24) String> tags) {}

    public record Report(@NotNull @Positive Long itemId, @NotBlank @Size(max = 30) String reportType,
                         @NotBlank @Size(max = 500) String content) {}

    public record Decision(@NotNull @Positive Long reportId, @NotBlank @Size(max = 30) String decision,
                           @Size(max = 230) String remark) {}

    public record Dictionary(@NotBlank @Size(max = 10) String action, @Positive Long id,
                             @Size(max = 50) String name, @Min(0) Long parentId, @Min(0) Integer sortNo) {}

    public record PublishCheck(@NotEmpty @Size(max = 10) List<@NotNull @Positive Long> categoryIds) {}
}
