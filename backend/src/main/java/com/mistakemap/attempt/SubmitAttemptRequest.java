package com.mistakemap.attempt;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record SubmitAttemptRequest(
        @NotNull @Positive Long questionId,
        @NotBlank @Size(max = 1000) String answer,
        @NotBlank @Size(max = 4000) String reasoning,
        @NotNull @Min(1) @Max(5) Integer confidence,
        @NotNull @Min(0) Integer timeTakenSeconds
) {
}
