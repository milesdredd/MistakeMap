package com.mistakemap.catalog;

import com.mistakemap.auth.AppUser;
import com.mistakemap.course.Course;
import com.mistakemap.course.CourseRepository;
import com.mistakemap.web.ApiException;
import java.util.List;
import java.util.Locale;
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
    private final CourseRepository courseRepository;

    public TeacherQuestionService(
            QuestionRepository questionRepository,
            MisconceptionCatalogRepository catalogRepository,
            CourseRepository courseRepository
    ) {
        this.questionRepository = questionRepository;
        this.catalogRepository = catalogRepository;
        this.courseRepository = courseRepository;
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
            course = courseRepository.findById(courseId)
                    .orElseThrow(() -> new ApiException(
                            HttpStatus.NOT_FOUND,
                            "Course not found"
                    ));
            exam = course.getExam();
        }
        String misconceptionKey = normalize(request.primaryMisconceptionKey());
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

        String answerType = normalize(request.answerType());
        if (answerType == null) {
            answerType = DEFAULT_ANSWER_TYPE;
        }

        Question question = new Question(
                "teacher-" + UUID.randomUUID(),
                exam,
                requireTrimmed(request.topic()),
                requireTrimmed(request.subtopic()),
                requireTrimmed(request.difficulty()).toUpperCase(Locale.ROOT),
                requireTrimmed(request.prompt()),
                answerType.toUpperCase(Locale.ROOT),
                requireTrimmed(request.correctAnswer()),
                requireTrimmed(request.explanation()),
                misconception.getKey(),
                true,
                teacher.getId(),
                course == null ? null : course.getId()
        );
        question.addTargetMisconception(misconception);
        questionRepository.save(question);
        return TeacherQuestionResponse.from(question);
    }

    @Transactional(readOnly = true)
    public List<TeacherQuestionResponse> listQuestions() {
        return questionRepository.findAllByOrderByIdDesc()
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
