package com.mistakemap.course;

import java.time.Instant;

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
        Long createdBy,
        Instant createdAt,
        long subscribedStudentCount
) {

    public static CourseResponse from(Course course, long subscribedStudentCount) {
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
                course.getCreatedBy(),
                course.getCreatedAt(),
                subscribedStudentCount
        );
    }
}
