package com.mistakemap.course;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

public record CreateCourseRequest(
        @NotBlank @Size(max = 120) String name,
        @Size(max = 2000) String description,
        @NotBlank @Size(max = 40) String exam,
        @Size(max = 120) String duration,
        java.time.Instant startTiming,
        @Size(max = 200) String classTiming,
        @Size(max = 4000) String examDetails,
        @Size(max = 20000) String detailsMarkdown,
        List<String> topics
) {
}
