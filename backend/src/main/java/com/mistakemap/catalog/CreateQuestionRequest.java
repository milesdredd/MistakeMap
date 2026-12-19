package com.mistakemap.catalog;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

public record CreateQuestionRequest(
        @NotBlank @Size(max = 2000) String prompt,
        @NotBlank @Size(max = 40) String exam,
        @NotBlank @Size(max = 80) String topic,
        @NotBlank @Size(max = 80) String subtopic,
        @NotBlank @Size(max = 20) String difficulty,
        @Size(max = 20) String answerType,
        @Size(max = 1000) String correctAnswer,
        @NotBlank @Size(max = 4000) String explanation,
        @Size(max = 100) String primaryMisconceptionKey,
        @Size(min = 4, max = 4) List<@NotBlank @Size(max = 1000) String> options,
        Integer correctOptionIndex
) {
}
