package com.mistakemap.analytics;

import com.mistakemap.auth.AppUser;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TeacherAnalyticsService {

    private static final int TOP_MISCONCEPTIONS_LIMIT = 3;

    private final MisconceptionAnalyticsRepository analyticsRepository;

    public TeacherAnalyticsService(
            MisconceptionAnalyticsRepository analyticsRepository
    ) {
        this.analyticsRepository = analyticsRepository;
    }

    @Transactional(readOnly = true)
    public TeacherAnalyticsResponse getMisconceptionAnalytics(
            AppUser teacher,
            String topic,
            String exam
    ) {
        String topicFilter = normalizeFilter(topic);
        String examFilter = normalizeFilter(exam);
        String topicParameter = topicFilter == null ? "" : topicFilter;
        String examParameter = examFilter == null ? "" : examFilter;

        List<MisconceptionStat> misconceptions = analyticsRepository
                .aggregateConfirmedMisconceptions(
                        teacher.getId(),
                        topicParameter,
                        examParameter
                )
                .stream()
                .map(projection -> new MisconceptionStat(
                        projection.getMisconceptionKey(),
                        projection.getLabel(),
                        projection.getTopic(),
                        projection.getExam(),
                        projection.getAffectedStudentCount(),
                        projection.getConfirmedRecordCount()
                ))
                .toList();

        long totalAffectedStudents = misconceptions.isEmpty()
                ? 0
                : analyticsRepository.countDistinctAffectedStudents(
                        teacher.getId(),
                        topicParameter,
                        examParameter
                );
        long totalConfirmedRecords = misconceptions.stream()
                .mapToLong(MisconceptionStat::confirmedRecordCount)
                .sum();
        List<MisconceptionStat> mostFrequent = misconceptions.stream()
                .limit(TOP_MISCONCEPTIONS_LIMIT)
                .toList();

        TeacherAnalyticsResponse.Summary summary =
                new TeacherAnalyticsResponse.Summary(
                        totalAffectedStudents,
                        totalConfirmedRecords,
                        mostFrequent
                );
        return new TeacherAnalyticsResponse(summary, misconceptions);
    }

    private String normalizeFilter(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
