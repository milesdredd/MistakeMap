package com.mistakemap.attempt;

import com.mistakemap.auth.AppUser;
import com.mistakemap.catalog.QuestionRepository;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MasteryService {

    public static final int REQUIRED_QUALIFYING_ATTEMPTS = 2;
    public static final String STATUS_IN_PROGRESS = "IN_PROGRESS";
    public static final String STATUS_MASTERED = "MASTERED";

    private final StudentMisconceptionRepository misconceptionRepository;
    private final MasteryEventRepository masteryEventRepository;
    private final AttemptRepository attemptRepository;
    private final QuestionRepository questionRepository;

    public MasteryService(
            StudentMisconceptionRepository misconceptionRepository,
            MasteryEventRepository masteryEventRepository,
            AttemptRepository attemptRepository,
            QuestionRepository questionRepository
    ) {
        this.misconceptionRepository = misconceptionRepository;
        this.masteryEventRepository = masteryEventRepository;
        this.attemptRepository = attemptRepository;
        this.questionRepository = questionRepository;
    }

    @Transactional
    public void recordQualifyingAttempt(Attempt correctAttempt) {
        if (correctAttempt == null
                || correctAttempt.getId() == null
                || !correctAttempt.isCorrect()
                || correctAttempt.getSubmittedAt() == null
                || correctAttempt.getStudent() == null
                || correctAttempt.getStudent().getId() == null
                || correctAttempt.getQuestion() == null
                || correctAttempt.getQuestion().getId() == null) {
            return;
        }

        AppUser student = correctAttempt.getStudent();
        Long studentId = student.getId();
        Instant submittedAt = correctAttempt.getSubmittedAt();
        List<String> targetKeys = questionRepository.findTargetMisconceptionKeys(
                correctAttempt.getQuestion().getId()
        );
        if (targetKeys.isEmpty()) {
            return;
        }

        List<StudentMisconception> confirmed = misconceptionRepository
                .findConfirmedByStudentAndKeys(
                        studentId,
                        ConfirmationState.CONFIRMED,
                        targetKeys
                );
        Map<String, Instant> earliestConfirmedByKey = new LinkedHashMap<>();
        for (StudentMisconception misconception : confirmed) {
            if (misconception == null
                    || misconception.getConfirmedMisconceptionKey() == null
                    || misconception.getConfirmedMisconceptionKey().isBlank()
                    || misconception.getConfirmedAt() == null) {
                continue;
            }
            String key = misconception.getConfirmedMisconceptionKey();
            Instant existing = earliestConfirmedByKey.get(key);
            if (existing == null || misconception.getConfirmedAt().isBefore(existing)) {
                earliestConfirmedByKey.put(key, misconception.getConfirmedAt());
            }
        }

        for (Map.Entry<String, Instant> entry : earliestConfirmedByKey.entrySet()) {
            String misconceptionKey = entry.getKey();
            Instant confirmedAt = entry.getValue();
            if (confirmedAt == null || !submittedAt.isAfter(confirmedAt)) {
                continue;
            }
            if (masteryEventRepository
                    .findByStudentAndMisconceptionAndType(
                            studentId,
                            misconceptionKey,
                            MasteryEvent.MASTERED
                    )
                    .size() > 0) {
                continue;
            }
            List<Object[]> qualifying = attemptRepository.findQualifyingCorrectAttemptRefs(
                    studentId,
                    misconceptionKey,
                    confirmedAt,
                    REQUIRED_QUALIFYING_ATTEMPTS
            );
            if (qualifying.size() < REQUIRED_QUALIFYING_ATTEMPTS) {
                continue;
            }
            Long secondAttemptId = ((Number) qualifying.get(1)[0]).longValue();
            Attempt masteringAttempt = attemptRepository.findById(secondAttemptId)
                    .orElseThrow(() -> new IllegalStateException(
                            "Qualifying mastery attempt disappeared: " + secondAttemptId
                    ));
            Instant masteredAt = masteringAttempt.getSubmittedAt();
            masteryEventRepository.save(new MasteryEvent(
                    student,
                    masteringAttempt,
                    misconceptionKey,
                    MasteryEvent.MASTERED,
                    masteredAt == null ? submittedAt : masteredAt
            ));
        }
    }

    @Transactional(readOnly = true)
    public MasterySnapshot getSnapshot(Long studentId, String misconceptionKey) {
        return getSnapshot(studentId, misconceptionKey, null);
    }

    @Transactional(readOnly = true)
    public MasterySnapshot getSnapshotForTeacher(
            Long teacherId,
            Long studentId,
            String misconceptionKey
    ) {
        if (teacherId == null) {
            return getSnapshot(studentId, misconceptionKey);
        }
        return getSnapshot(studentId, misconceptionKey, teacherId);
    }

    private MasterySnapshot getSnapshot(
            Long studentId,
            String misconceptionKey,
            Long teacherId
    ) {
        if (studentId == null
                || misconceptionKey == null
                || misconceptionKey.isBlank()) {
            return new MasterySnapshot(null, 0, null);
        }

        Instant earliestConfirmedAt = teacherId == null
                ? misconceptionRepository.findEarliestConfirmedAt(
                        studentId,
                        misconceptionKey,
                        ConfirmationState.CONFIRMED
                )
                : misconceptionRepository.findEarliestConfirmedAtVisibleToTeacher(
                        studentId,
                        misconceptionKey,
                        ConfirmationState.CONFIRMED,
                        teacherId
                );
        if (earliestConfirmedAt == null) {
            return new MasterySnapshot(null, 0, null);
        }

        long qualifyingAttempts = teacherId == null
                ? attemptRepository.countQualifyingCorrectAttempts(
                        studentId,
                        misconceptionKey,
                        earliestConfirmedAt
                )
                : attemptRepository.countQualifyingCorrectAttemptsVisibleToTeacher(
                        studentId,
                        misconceptionKey,
                        earliestConfirmedAt,
                        teacherId
                );
        List<MasteryEvent> masteredEvents = teacherId == null
                ? masteryEventRepository.findByStudentAndMisconceptionAndType(
                        studentId,
                        misconceptionKey,
                        MasteryEvent.MASTERED
                )
                : masteryEventRepository.findVisibleToTeacherByStudentAndMisconceptionAndType(
                        studentId,
                        misconceptionKey,
                        MasteryEvent.MASTERED,
                        teacherId
                );
        boolean mastered = !masteredEvents.isEmpty();
        Instant masteredAt = masteredEvents.isEmpty()
                ? null
                : masteredEvents.get(0).getCreatedAt();
        int boundedCount = qualifyingAttempts > Integer.MAX_VALUE
                ? Integer.MAX_VALUE
                : (int) qualifyingAttempts;

        return new MasterySnapshot(
                mastered ? STATUS_MASTERED : STATUS_IN_PROGRESS,
                boundedCount,
                masteredAt
        );
    }

    public record MasterySnapshot(
            String status,
            int qualifyingAttemptCount,
            Instant masteredAt
    ) {
    }
}
