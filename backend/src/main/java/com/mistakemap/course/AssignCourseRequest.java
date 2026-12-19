package com.mistakemap.course;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record AssignCourseRequest(
        @NotNull @Positive Long courseId
) {
}
