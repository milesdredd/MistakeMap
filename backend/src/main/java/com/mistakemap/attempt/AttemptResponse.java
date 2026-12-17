package com.mistakemap.attempt;

import java.time.Instant;

public record AttemptResponse(
        Long id,
        Long questionId,
        String submittedAnswer,
        String reasoning,
        Integer confidence,
        Integer timeTakenSeconds,
        boolean correct,
        Instant submittedAt,
        String idempotencyKey,
        MisconceptionAnalysisResponse analysis
) {
}
