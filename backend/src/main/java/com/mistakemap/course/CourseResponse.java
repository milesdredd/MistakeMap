package com.mistakemap.course;

import java.time.Instant;
import java.util.List;

public record CourseResponse(
        Long id,
        String name,
        String description,
        String exam,
        String duration,
        java.time.Instant startTiming,
        String classTiming,
        String examDetails,
        String detailsMarkdown,
        List<String> topics,
        Long createdBy,
        Instant createdAt,
        long subscribedStudentCount
) {

    public static CourseResponse from(
            Course course,
            List<String> topics,
            long subscribedStudentCount
    ) {
        return new CourseResponse(
                course.getId(),
                course.getName(),
                course.getDescription(),
                course.getExam(),
                course.getDuration(),
                course.getStartTiming(),
                course.getClassTiming(),
                course.getExamDetails(),
                course.getDetailsMarkdown(),
                topics == null ? List.of() : topics,
                course.getCreatedBy(),
                course.getCreatedAt(),
                subscribedStudentCount
        );
    }
}
