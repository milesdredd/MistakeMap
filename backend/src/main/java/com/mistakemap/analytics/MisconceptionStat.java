package com.mistakemap.analytics;

public record MisconceptionStat(
        String misconceptionKey,
        String label,
        String topic,
        String exam,
        long affectedStudentCount,
        long confirmedRecordCount
) {
}
