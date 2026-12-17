package com.mistakemap.attempt;

import java.time.Instant;

public record MisconceptionAnalysisResponse(
        String status,
        MisconceptionView proposed,
        MisconceptionView confirmed,
        boolean corrected,
        Instant proposedAt,
        Instant confirmedAt,
        String masteryStatus,
        int qualifyingAttemptCount,
        Instant masteredAt
) {
}
