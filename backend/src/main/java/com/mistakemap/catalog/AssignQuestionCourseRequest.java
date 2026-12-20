package com.mistakemap.catalog;

import jakarta.validation.constraints.NotNull;

public record AssignQuestionCourseRequest(
        @NotNull Long courseId
) {
}
