package com.mistakemap.performance;

import java.time.Instant;

public record AttemptPerformance(
        Long attemptId,
        Long questionId,
        String exam,
        String topic,
        String subtopic,
        boolean correct,
        Integer confidence,
        Integer timeTakenSeconds,
        Instant submittedAt
) {
}
