package com.mistakemap.catalog;

import com.mistakemap.auth.AppUser;
import com.mistakemap.auth.DemoSessionService;
import com.mistakemap.web.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/questions")
public class QuestionController {

    private static final int DEFAULT_LIMIT = 10;
    private static final int MAX_LIMIT = 50;

    private final QuestionRepository questionRepository;
    private final AdaptiveQuestionService adaptiveQuestionService;
    private final DemoSessionService sessionService;

    public QuestionController(
            QuestionRepository questionRepository,
            AdaptiveQuestionService adaptiveQuestionService,
            DemoSessionService sessionService
    ) {
        this.questionRepository = questionRepository;
        this.adaptiveQuestionService = adaptiveQuestionService;
        this.sessionService = sessionService;
    }

    @GetMapping
    public List<QuestionSummary> listQuestions(
            @RequestParam(required = false) String exam,
            @RequestParam(required = false) String topic,
            @RequestParam(defaultValue = "" + DEFAULT_LIMIT) int limit,
            HttpServletRequest request
    ) {
        AppUser student = sessionService.currentStudent(request);
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "limit must be between 1 and " + MAX_LIMIT
            );
        }

        String normalizedExam = normalizeFilter(exam);
        String normalizedTopic = normalizeFilter(topic);
        Pageable pageable = PageRequest.of(0, limit);

        List<Question> questions;
        if (normalizedExam != null && normalizedTopic != null) {
            questions = questionRepository.findEligibleForStudentByExamAndTopic(
                    student.getId(),
                    student.getCourseId(),
                    normalizedExam,
                    normalizedTopic,
                    pageable
            );
        } else if (normalizedExam != null) {
            questions = questionRepository.findEligibleForStudentByExam(
                    student.getId(),
                    student.getCourseId(),
                    normalizedExam,
                    pageable
            );
        } else if (normalizedTopic != null) {
            questions = questionRepository.findEligibleForStudentByTopic(
                    student.getId(),
                    student.getCourseId(),
                    normalizedTopic,
                    pageable
            );
        } else {
            questions = questionRepository.findEligibleForStudent(
                    student.getId(),
                    student.getCourseId(),
                    pageable
            );
        }

        return questions.stream().map(QuestionSummary::from).toList();
    }

    @GetMapping("/adaptive")
    public List<QuestionSummary> adaptiveQuestions(
            @RequestParam(required = false) String exam,
            @RequestParam(required = false) String topic,
            @RequestParam(defaultValue = "" + DEFAULT_LIMIT) int limit,
            HttpServletRequest request
    ) {
        AppUser student = sessionService.currentStudent(request);
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "limit must be between 1 and " + MAX_LIMIT
            );
        }
        return adaptiveQuestionService.selectQuestions(
                student,
                normalizeFilter(exam),
                normalizeFilter(topic),
                limit
        );
    }

    private String normalizeFilter(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
