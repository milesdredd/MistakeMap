package com.mistakemap.attempt;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ConfirmAnalysisRequest(
        @NotBlank @Size(max = 100) String confirmedMisconceptionKey
) {
}
