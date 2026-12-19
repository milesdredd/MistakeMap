package com.mistakemap.ai;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record GenerateAiVariantRequest(
        @NotNull @Positive Long studentId
) {
}
