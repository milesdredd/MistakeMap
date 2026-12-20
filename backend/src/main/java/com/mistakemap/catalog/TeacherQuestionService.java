package com.mistakemap.catalog;

import com.mistakemap.ai.AiQuestionService;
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

    public static final String DEFAULT_MISCONCEPTION_KEY = "general.unclassified_error";
    private static final String DEFAULT_ANSWER_TYPE = "EXACT";

    private final QuestionRepository questionRepository;
    private final MisconceptionCatalogRepository catalogRepository;
  
    private final AiQuestionService aiQuestionService;
    private final CourseService courseService;

    public TeacherQuestionService(
            QuestionRepository questionRepository,
            MisconceptionCatalogRepository catalogRepository,
            AiQuestionService aiQuestionService,
            CourseService courseService
    ) {
        this.questionRepository = questionRepository;
        this.catalogRepository = catalogRepository;
        this.aiQuestionService = aiQuestionService;
        this.courseService = courseService;
    }

    @Transactional
    public TeacherQuestionResponse createQuestion(
            AppUser teacher,
            Long courseId,
            CreateQuestionRequest request
    ) {
        if (request == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Question request is required");
        }
        String prompt = requireTrimmed("prompt", request.prompt());
        requireTrimmed("exam", request.exam());
        String topic = requireTrimmed("topic", request.topic());
        String subtopic = requireTrimmed("subtopic", request.subtopic());
        String difficulty = requireTrimmed("difficulty", request.difficulty())
                .toUpperCase(Locale.ROOT);
        if (courseId == null) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "Course-scoped question creation requires an owned course"
            );
        }
        Course course = courseService.requireOwnedCourse(teacher, courseId);
        String exam = course.getExam();
        String answerType = normalize(request.answerType());
        if (answerType == null) {
            answerType = DEFAULT_ANSWER_TYPE;
        }

        String correctAnswer = normalize(request.correctAnswer());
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
        } else if (correctAnswer == null) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "Correct answer is required"
            );
        }

        String explanation = normalize(request.explanation());
        String misconceptionKey = normalize(request.primaryMisconceptionKey());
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
        if (misconceptionKey == null) {
            misconceptionKey = DEFAULT_MISCONCEPTION_KEY;
        }
        final String resolvedMisconceptionKey = misconceptionKey;
        MisconceptionCatalog misconception = catalogRepository
                .findById(resolvedMisconceptionKey)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "Unknown misconception key: " + resolvedMisconceptionKey
                ));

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
                course.getId(),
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

    @Transactional
    public TeacherQuestionResponse assignQuestionToCourse(
            AppUser teacher,
            Long questionId,
            Long courseId
    ) {
        if (courseId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "courseId is required");
        }
        Question question = questionRepository.findById(questionId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "Question not found"
                ));
        if (teacher == null
                || teacher.getId() == null
                || question.getCreatedBy() == null
                || !question.getCreatedBy().equals(teacher.getId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Question access required");
        }
        if (question.getVisibility() == QuestionVisibility.PUBLIC_CATALOG) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "Public catalog questions cannot be reassigned"
            );
        }
        Course course = courseService.requireOwnedCourse(teacher, courseId);
        question.assignToCourse(course.getId(), course.getExam());
        questionRepository.save(question);
        return TeacherQuestionResponse.from(question);
    }

    private String normalize(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String requireTrimmed(String field, String value) {
        if (value == null || value.isBlank()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    field + " is required"
            );
        }
        return value.strip();
    }
}
