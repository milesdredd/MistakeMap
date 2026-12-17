package com.mistakemap.analytics;

import java.util.List;

public record TeacherAnalyticsResponse(
        Summary summary,
        List<MisconceptionStat> misconceptions
) {

    public record Summary(
            long totalAffectedStudents,
            long totalConfirmedRecords,
            List<MisconceptionStat> mostFrequentMisconceptions
    ) {
    }
}
