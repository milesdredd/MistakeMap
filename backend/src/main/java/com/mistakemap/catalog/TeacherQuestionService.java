package com.mistakemap.catalog;

import com.mistakemap.ai.AiQuestionService;
import com.mistakemap.ai.AiQuestionVerifier;
import com.mistakemap.auth.AppUser;
import com.mistakemap.course.Course;
import com.mistakemap.course.CourseRepository;
import com.mistakemap.course.CourseService;
import com.mistakemap.web.ApiException;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TeacherQuestionService {

    private static final String DEFAULT_ANSWER_TYPE = "EXACT";

    private final QuestionRepository questionRepository;
    private final MisconceptionCatalogRepository catalogRepository;
    private final CourseRepository courseRepository;
    private final TopicWeaknessCatalog topicWeaknessCatalog;
    private final AiQuestionService aiQuestionService;
    private final AiQuestionVerifier questionVerifier;
    private final CourseService courseService;

    public TeacherQuestionService(
            QuestionRepository questionRepository,
            MisconceptionCatalogRepository catalogRepository,
            CourseRepository courseRepository,
            TopicWeaknessCatalog topicWeaknessCatalog,
            AiQuestionService aiQuestionService,
            AiQuestionVerifier questionVerifier,
            CourseService courseService
    ) {
        this.questionRepository = questionRepository;
        this.catalogRepository = catalogRepository;
        this.courseRepository = courseRepository;
        this.topicWeaknessCatalog = topicWeaknessCatalog;
        this.aiQuestionService = aiQuestionService;
        this.questionVerifier = questionVerifier;
        this.courseService = courseService;
    }

    @Transactional
    public TeacherQuestionResponse createQuestion(
            AppUser teacher,
            CreateQuestionRequest request
    ) {
        return createQuestion(teacher, null, request);
    }

    @Transactional
    public TeacherQuestionResponse createQuestion(
            AppUser teacher,
            Long courseId,
            CreateQuestionRequest request
    ) {
        Course course = null;
        String exam = requireTrimmed(request.exam());
        if (courseId != null) {
            course = courseService.requireOwnedCourse(teacher, courseId);
            exam = course.getExam();
        }
        String answerType = normalize(request.answerType());
        if (answerType == null) {
            answerType = DEFAULT_ANSWER_TYPE;
        }

        String correctAnswer = requireTrimmed(request.correctAnswer());
        String optionA = null;
        String optionB = null;
        String optionC = null;
        String optionD = null;
        List<String> normalizedOptions = List.of();
        if (request.options() != null) {
            List<String> rawOptions = request.options();
            if (rawOptions.size() != 4) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "Multiple-choice questions need exactly 4 options"
                );
            }
            normalizedOptions = rawOptions.stream()
                    .map(value -> value == null ? "" : value.strip())
                    .toList();
            if (normalizedOptions.stream().anyMatch(String::isEmpty)) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "All 4 options are required"
                );
            }
            Set<String> uniqueOptions = new HashSet<>();
            for (String value : normalizedOptions) {
                uniqueOptions.add(value.toUpperCase(Locale.ROOT));
            }
            if (uniqueOptions.size() != 4) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "Options must be different from one another"
                );
            }
            Integer correctIndex = request.correctOptionIndex();
            if (correctIndex == null || correctIndex < 0 || correctIndex > 3) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "Choose one correct option (index 0-3)"
                );
            }
            optionA = normalizedOptions.get(0);
            optionB = normalizedOptions.get(1);
            optionC = normalizedOptions.get(2);
            optionD = normalizedOptions.get(3);
            correctAnswer = normalizedOptions.get(correctIndex);
            answerType = "MCQ";
        } else if (correctAnswer.isEmpty()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "Correct answer is required"
            );
        }

        String explanation = normalize(request.explanation());
        String prompt = requireTrimmed(request.prompt());
        String topic = requireTrimmed(request.topic());
        String subtopic = requireTrimmed(request.subtopic());
        String difficulty = requireTrimmed(request.difficulty()).toUpperCase(Locale.ROOT);
        String misconceptionKey = normalize(request.primaryMisconceptionKey());
        if (TopicWeaknessCatalog.LEGACY_UNCLASSIFIED_KEY.equals(misconceptionKey)) {
            misconceptionKey = null;
        }
        if (explanation == null) {
            AiQuestionService.QuestionEnrichment enrichment =
                    aiQuestionService.enrichQuestion(
                            prompt,
                            normalizedOptions,
                            correctAnswer,
                            topic,
                            subtopic,
                            difficulty
                    );
            explanation = enrichment.explanation();
            if (misconceptionKey == null) {
                misconceptionKey = enrichment.misconceptionKey();
            }
        }
        if (questionVerifier != null) {
            AiQuestionVerifier.VerifiedQuestion verified = questionVerifier.verify(
                    prompt,
                    normalizedOptions,
                    correctAnswer,
                    explanation,
                    topic,
                    subtopic
            );
            if (verified != null) {
                if (verified.correctAnswer() != null && !verified.correctAnswer().isBlank()) {
                    correctAnswer = verified.correctAnswer();
                }
                if (verified.explanation() != null && !verified.explanation().isBlank()) {
                    explanation = verified.explanation();
                }
            }
        }
        final MisconceptionCatalog misconception;
        if (misconceptionKey == null) {
            misconception = topicWeaknessCatalog.ensureForTopic(
                    topic,
                    subtopic,
                    exam
            );
        } else {
            String resolvedMisconceptionKey = misconceptionKey;
            misconception = catalogRepository
                    .findById(resolvedMisconceptionKey)
                    .orElseThrow(() -> new ApiException(
                            HttpStatus.BAD_REQUEST,
                            "Unknown misconception key: " + resolvedMisconceptionKey
                    ));
        }

        Question question = new Question(
                "teacher-" + UUID.randomUUID(),
                exam,
                topic,
                subtopic,
                difficulty,
                prompt,
                answerType.toUpperCase(Locale.ROOT),
                correctAnswer,
                explanation,
                misconception.getKey(),
                true,
                QuestionVisibility.RESTRICTED,
                teacher.getId(),
                course == null ? null : course.getId(),
                optionA,
                optionB,
                optionC,
                optionD,
                null,
                null,
                false,
                false,
                null
        );
        question.addTargetMisconception(misconception);
        questionRepository.save(question);
        return TeacherQuestionResponse.from(question);
    }

    @Transactional
    public TeacherQuestionResponse assignQuestionToCourse(
            AppUser teacher,
            Long questionId,
            Long courseId
    ) {
        Course course = courseService.requireOwnedCourse(teacher, courseId);
        Question question = questionRepository.findById(questionId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "Question not found"
                ));
        if (question.getCreatedBy() == null
                || !question.getCreatedBy().equals(teacher.getId())) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "You do not own this question"
                );
        }
        question.setCourseId(course.getId());
        questionRepository.save(question);
        return TeacherQuestionResponse.from(question);
    }

    @Transactional(readOnly = true)
    public List<TeacherQuestionResponse> listCourseQuestions(
            AppUser teacher,
            Long courseId
    ) {
        courseService.requireOwnedCourse(teacher, courseId);
        return questionRepository
                .findActiveForCourse(courseId)
                .stream()
                .map(TeacherQuestionResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<TeacherQuestionResponse> listQuestions(AppUser teacher) {
        return questionRepository
                .findAllByCreatedByOrderByIdDesc(teacher.getId())
                .stream()
                .map(TeacherQuestionResponse::from)
                .toList();
    }

    private String normalize(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String requireTrimmed(String value) {
        return value == null ? "" : value.strip();
    }
}
