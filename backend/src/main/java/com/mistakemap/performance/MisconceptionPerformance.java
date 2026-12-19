package com.mistakemap.performance;

import java.time.Instant;

public record MisconceptionPerformance(
        String misconceptionKey,
        String label,
        long confirmedCount,
        String masteryStatus,
        int qualifyingAttemptCount,
        Instant masteredAt
) {
}
