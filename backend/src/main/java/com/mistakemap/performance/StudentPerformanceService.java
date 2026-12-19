package com.mistakemap.performance;

import com.mistakemap.attempt.Attempt;
import com.mistakemap.attempt.AttemptRepository;
import com.mistakemap.attempt.ConfirmationState;
import com.mistakemap.attempt.MasteryService;
import com.mistakemap.attempt.StudentMisconception;
import com.mistakemap.attempt.StudentMisconceptionRepository;
import com.mistakemap.auth.AppUser;
import com.mistakemap.auth.AppUserRepository;
import com.mistakemap.auth.UserRole;
import com.mistakemap.catalog.MisconceptionCatalog;
import com.mistakemap.catalog.MisconceptionCatalogRepository;
import com.mistakemap.course.Course;
import com.mistakemap.course.CourseRepository;
import com.mistakemap.web.ApiException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StudentPerformanceService {

    private static final int RECENT_ATTEMPT_LIMIT = 10;

    private final AttemptRepository attemptRepository;
    private final StudentMisconceptionRepository misconceptionRepository;
    private final MisconceptionCatalogRepository catalogRepository;
    private final MasteryService masteryService;
    private final AppUserRepository userRepository;
    private final CourseRepository courseRepository;

    public StudentPerformanceService(
            AttemptRepository attemptRepository,
            StudentMisconceptionRepository misconceptionRepository,
            MisconceptionCatalogRepository catalogRepository,
            MasteryService masteryService,
            AppUserRepository userRepository,
            CourseRepository courseRepository
    ) {
        this.attemptRepository = attemptRepository;
        this.misconceptionRepository = misconceptionRepository;
        this.catalogRepository = catalogRepository;
        this.masteryService = masteryService;
        this.userRepository = userRepository;
        this.courseRepository = courseRepository;
    }

    @Transactional(readOnly = true)
    public StudentPerformanceResponse describe(AppUser student) {
        Long studentId = student.getId();
        long totalAttempts = attemptRepository.countByStudentId(studentId);
        long correctAttempts = attemptRepository.countByStudentIdAndCorrectTrue(studentId);
        long incorrectAttempts = Math.max(0, totalAttempts - correctAttempts);
        double accuracyPercent = totalAttempts == 0
                ? 0.0
                : Math.round((correctAttempts * 10000.0) / totalAttempts) / 100.0;
        Double rawAverageConfidence = attemptRepository
                .findAverageConfidenceByStudentId(studentId);
        double averageConfidence = rawAverageConfidence == null
                ? 0.0
                : Math.round(rawAverageConfidence * 100.0) / 100.0;
        Double rawAverageTime = attemptRepository
                .findAverageTimeTakenSecondsByStudentId(studentId);
        double averageTimeTakenSeconds = rawAverageTime == null
                ? 0.0
                : Math.round(rawAverageTime * 100.0) / 100.0;
        long marks = correctAttempts;
        double percentage = accuracyPercent;
        Instant lastAttemptAt = attemptRepository.findLastSubmittedAtByStudentId(studentId);

        List<AttemptPerformance> recentAttempts = attemptRepository
                .findRecentByStudentId(studentId, PageRequest.of(0, RECENT_ATTEMPT_LIMIT))
                .stream()
                .map(this::toAttemptPerformance)
                .toList();

        List<StudentMisconception> confirmed = misconceptionRepository
                .findConfirmedByStudentId(studentId, ConfirmationState.CONFIRMED);
        Map<String, Long> confirmedCounts = new LinkedHashMap<>();
        for (StudentMisconception misconception : confirmed) {
            String key = misconception.getConfirmedMisconceptionKey();
            if (key != null && !key.isBlank()) {
                confirmedCounts.merge(key, 1L, Long::sum);
            }
        }

        Map<String, MisconceptionCatalog> catalogByKey = catalogRepository
                .findAllById(confirmedCounts.keySet())
                .stream()
                .collect(Collectors.toMap(
                        MisconceptionCatalog::getKey,
                        Function.identity(),
                        (first, second) -> first
                ));

        List<MisconceptionPerformance> misconceptions = new ArrayList<>();
        long masteredCount = 0;
        for (Map.Entry<String, Long> entry : confirmedCounts.entrySet()) {
            String key = entry.getKey();
            MasteryService.MasterySnapshot snapshot =
                    masteryService.getSnapshot(studentId, key);
            boolean mastered = MasteryService.STATUS_MASTERED.equals(snapshot.status());
            if (mastered) {
                masteredCount += 1;
            }
            MisconceptionCatalog catalog = catalogByKey.get(key);
            misconceptions.add(new MisconceptionPerformance(
                    key,
                    catalog == null ? key : catalog.getLabel(),
                    entry.getValue(),
                    snapshot.status(),
                    snapshot.qualifyingAttemptCount(),
                    snapshot.masteredAt()
            ));
        }
        misconceptions.sort(Comparator
                .comparingLong(MisconceptionPerformance::confirmedCount)
                .reversed()
                .thenComparing(MisconceptionPerformance::misconceptionKey));

        Course course = student.getCourseId() == null
                ? null
                : courseRepository.findById(student.getCourseId()).orElse(null);

        return new StudentPerformanceResponse(
                studentId,
                student.getUsername(),
                student.getDisplayName(),
                course == null ? null : course.getId(),
                course == null ? null : course.getName(),
                course == null ? null : course.getExam(),
                totalAttempts,
                correctAttempts,
                incorrectAttempts,
                accuracyPercent,
                marks,
                percentage,
                averageConfidence,
                averageTimeTakenSeconds,
                confirmedCounts.size(),
                confirmed.size(),
                masteredCount,
                lastAttemptAt,
                misconceptions,
                recentAttempts
        );
    }

    @Transactional(readOnly = true)
    public List<StudentPerformanceResponse> describeAllStudents(Long courseId) {
        if (courseId == null) {
            return describeAllStudents();
        }
        return userRepository
                .findAllByRoleAndCourseIdOrderByUsernameAsc(UserRole.STUDENT, courseId)
                .stream()
                .map(this::describe)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<StudentPerformanceResponse> describeAllStudents() {
        return userRepository.findAllByRoleOrderByUsernameAsc(UserRole.STUDENT)
                .stream()
                .map(this::describe)
                .toList();
    }

    @Transactional(readOnly = true)
    public StudentPerformanceResponse describeStudentById(Long studentId) {
        AppUser student = userRepository.findById(studentId)
                .filter(user -> user.getRole() == UserRole.STUDENT)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "Student not found"
                ));
        return describe(student);
    }

    private AttemptPerformance toAttemptPerformance(Attempt attempt) {
        var question = attempt.getQuestion();
        return new AttemptPerformance(
                attempt.getId(),
                question == null ? null : question.getId(),
                question == null ? null : question.getExam(),
                question == null ? null : question.getTopic(),
                question == null ? null : question.getSubtopic(),
                attempt.isCorrect(),
                attempt.getConfidence(),
                attempt.getTimeTakenSeconds(),
                attempt.getSubmittedAt()
        );
    }
}
