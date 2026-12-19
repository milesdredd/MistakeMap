package com.mistakemap.course;

import java.util.List;

public record StudentProfileResponse(
        Long id,
        String username,
        String displayName,
        String role,
        CourseResponse currentCourse,
        List<CourseResponse> availableCourses
) {
}
