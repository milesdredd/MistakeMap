package com.mistakemap.catalog;

import com.mistakemap.attempt.AttemptRepository;
import com.mistakemap.attempt.ConfirmationState;
import com.mistakemap.attempt.StudentMisconception;
import com.mistakemap.attempt.StudentMisconceptionRepository;
import com.mistakemap.auth.AppUser;
import com.mistakemap.course.Course;
import com.mistakemap.course.CourseRepository;
import com.mistakemap.geniffy.GeniffyMemoryService;
import com.mistakemap.geniffy.MemoryBriefingResponse;
import com.mistakemap.geniffy.MemorySummary;
import com.mistakemap.catalog.TopicWeaknessCatalog;
import com.mistakemap.syllabus.SharedSyllabusContext;
import com.mistakemap.syllabus.SharedSyllabusContextService;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdaptiveQuestionService {

    private final QuestionRepository questionRepository;
    private final StudentMisconceptionRepository misconceptionRepository;
    private final MisconceptionCatalogRepository catalogRepository;
    private final AttemptRepository attemptRepository;
    private final GeniffyMemoryService memoryService;
    private final SharedSyllabusContextService sharedSyllabusContextService;
    private final CourseRepository courseRepository;

    public AdaptiveQuestionService(
            QuestionRepository questionRepository,
            StudentMisconceptionRepository misconceptionRepository,
            MisconceptionCatalogRepository catalogRepository,
            AttemptRepository attemptRepository,
            GeniffyMemoryService memoryService,
            SharedSyllabusContextService sharedSyllabusContextService,
            CourseRepository courseRepository
    ) {
        this.questionRepository = questionRepository;
        this.misconceptionRepository = misconceptionRepository;
        this.catalogRepository = catalogRepository;
        this.attemptRepository = attemptRepository;
        this.memoryService = memoryService;
        this.sharedSyllabusContextService = sharedSyllabusContextService;
        this.courseRepository = courseRepository;
    }

    @Transactional(readOnly = true)
    public List<QuestionSummary> selectQuestions(
            AppUser student,
            String exam,
            String topic,
            int limit
    ) {
        String normalizedExam = normalizeFilter(exam);
        String normalizedTopic = normalizeFilter(topic);

        if (student.getCourseId() != null) {
            Course course = courseRepository.findById(student.getCourseId()).orElse(null);
            if (course == null) {
                return List.of();
            }
            normalizedExam = normalizeFilter(course.getExam());
        }

        List<Question> eligible = loadEligibleQuestions(
                student,
                normalizedExam,
                normalizedTopic
        );
        Set<Long> answeredCorrectly = new HashSet<>(
                attemptRepository.findCorrectlyAnsweredQuestionIdsByStudentId(student.getId())
        );

        Map<Long, Question> questionsById = new LinkedHashMap<>();
        List<AdaptiveQuestionRanker.QuestionCandidate> candidates = new ArrayList<>();
        for (Question question : eligible) {
            if (question == null
                    || question.getId() == null
                    || !QuestionAccessPolicy.isEligibleForStudent(question, student)
                    || answeredCorrectly.contains(question.getId())) {
                continue;
            }
            questionsById.putIfAbsent(question.getId(), question);
            Set<String> targetKeys = new HashSet<>();
            for (MisconceptionCatalog misconception : question.getTargetMisconceptions()) {
                if (misconception != null
                        && misconception.getKey() != null
                        && !misconception.getKey().isBlank()) {
                    targetKeys.add(misconception.getKey());
                }
            }
            candidates.add(new AdaptiveQuestionRanker.QuestionCandidate(
                    question.getId(),
                    question.getExam(),
                    question.getTopic(),
                    question.getSubtopic(),
                    question.getPrimaryMisconceptionKey(),
                    targetKeys
            ));
        }
        if (candidates.isEmpty()) {
            return List.of();
        }

        List<AdaptiveQuestionRanker.MisconceptionSignal> confirmedSignals =
                loadConfirmedSignals(student);
        List<String> memoryTexts = recallMemoryTexts(student);
        SharedSyllabusContext sharedContext = recallSharedSyllabusContext();

        return AdaptiveQuestionRanker.rank(
                        candidates,
                        confirmedSignals,
                        memoryTexts,
                        sharedContext
                ).stream()
                .limit(limit)
                .map(candidate -> questionsById.get(candidate.id()))
                .filter(Objects::nonNull)
                .map(QuestionSummary::from)
                .toList();
    }

    private List<Question> loadEligibleQuestions(
            AppUser student,
            String exam,
            String topic
    ) {
        if (exam != null && topic != null) {
            return questionRepository.findVisibleForAdaptiveByExamAndTopic(
                    student.getId(),
                    student.getCourseId(),
                    exam,
                    topic
            );
        }
        if (exam != null) {
            return questionRepository.findVisibleForAdaptiveByExam(
                    student.getId(),
                    student.getCourseId(),
                    exam
            );
        }
        if (topic != null) {
            return questionRepository.findVisibleForAdaptiveByTopic(
                    student.getId(),
                    student.getCourseId(),
                    topic
            );
        }
        return questionRepository.findVisibleForAdaptive(
                student.getId(),
                student.getCourseId()
        );
    }

    private List<AdaptiveQuestionRanker.MisconceptionSignal> loadConfirmedSignals(
            AppUser student
    ) {
        List<StudentMisconception> confirmed = misconceptionRepository
                .findConfirmedByStudentId(student.getId(), ConfirmationState.CONFIRMED);
        if (confirmed.isEmpty()) {
            return List.of();
        }

        Map<String, ConfirmedSignalAccumulator> grouped = new LinkedHashMap<>();
        for (StudentMisconception misconception : confirmed) {
            if (misconception == null
                    || misconception.getConfirmationState() != ConfirmationState.CONFIRMED) {
                continue;
            }
            String key = misconception.getConfirmedMisconceptionKey();
            if (key == null
                    || key.isBlank()
                    || TopicWeaknessCatalog.LEGACY_UNCLASSIFIED_KEY.equals(key)) {
                continue;
            }
            ConfirmedSignalAccumulator accumulator =
                    grouped.computeIfAbsent(key, ignored -> new ConfirmedSignalAccumulator());
            if (misconception.getAttempt() != null
                    && misconception.getAttempt().getQuestion() != null) {
                Question question = misconception.getAttempt().getQuestion();
                if (question.getTopic() != null && !question.getTopic().isBlank()) {
                    accumulator.topics.add(question.getTopic());
                }
                if (question.getSubtopic() != null && !question.getSubtopic().isBlank()) {
                    accumulator.subtopics.add(question.getSubtopic());
                }
            }
        }
        if (grouped.isEmpty()) {
            return List.of();
        }

        Map<String, MisconceptionCatalog> catalogByKey = catalogRepository
                .findAllById(grouped.keySet())
                .stream()
                .filter(Objects::nonNull)
                .collect(Collectors.toMap(
                        MisconceptionCatalog::getKey,
                        Function.identity(),
                        (first, second) -> first
                ));

        List<AdaptiveQuestionRanker.MisconceptionSignal> signals = new ArrayList<>();
        for (Map.Entry<String, ConfirmedSignalAccumulator> entry : grouped.entrySet()) {
            MisconceptionCatalog catalog = catalogByKey.get(entry.getKey());
            if (catalog == null) {
                continue;
            }
            signals.add(new AdaptiveQuestionRanker.MisconceptionSignal(
                    entry.getKey(),
                    catalog.getLabel(),
                    catalog.getDescription(),
                    Set.copyOf(entry.getValue().topics),
                    Set.copyOf(entry.getValue().subtopics)
            ));
        }
        return signals;
    }

    private List<String> recallMemoryTexts(AppUser student) {
        try {
            MemoryBriefingResponse response = memoryService.recall(student);
            if (response == null || response.memories() == null) {
                return List.of();
            }
            return response.memories().stream()
                    .filter(Objects::nonNull)
                    .map(MemorySummary::text)
                    .filter(text -> text != null && !text.isBlank())
                    .toList();
        } catch (RuntimeException exception) {
            return List.of();
        }
    }

    private SharedSyllabusContext recallSharedSyllabusContext() {
        try {
            SharedSyllabusContext context = sharedSyllabusContextService.recall();
            return context == null ? SharedSyllabusContext.empty() : context;
        } catch (RuntimeException exception) {
            return SharedSyllabusContext.empty();
        }
    }

    private String normalizeFilter(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static final class ConfirmedSignalAccumulator {
        private final Set<String> topics = new HashSet<>();
        private final Set<String> subtopics = new HashSet<>();
    }
}
