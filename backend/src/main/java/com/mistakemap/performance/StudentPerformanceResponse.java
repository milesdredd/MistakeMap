package com.mistakemap.performance;

import java.time.Instant;
import java.util.List;

public record StudentPerformanceResponse(
        Long studentId,
        String username,
        String displayName,
        Long courseId,
        String courseName,
        String courseExam,
        long totalAttempts,
        long correctAttempts,
        long incorrectAttempts,
        double accuracyPercent,
        long marks,
        double percentage,
        double averageConfidence,
        double averageTimeTakenSeconds,
        long confirmedMisconceptionCount,
        long confirmedRecordCount,
        long masteredMisconceptionCount,
        Instant lastAttemptAt,
        List<MisconceptionPerformance> misconceptions,
        List<AttemptPerformance> recentAttempts
) {
}
