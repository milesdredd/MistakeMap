package com.mistakemap.catalog;

import com.mistakemap.attempt.Attempt;
import com.mistakemap.attempt.AttemptRepository;
import com.mistakemap.auth.AppUser;
import com.mistakemap.auth.DemoSessionService;
import com.mistakemap.course.CourseRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CourseQuestionController {

    private final DemoSessionService sessionService;
    private final QuestionRepository questionRepository;
    private final CourseRepository courseRepository;
    private final AttemptRepository attemptRepository;
    private final TeacherQuestionService teacherQuestionService;

    public CourseQuestionController(
            DemoSessionService sessionService,
            QuestionRepository questionRepository,
            CourseRepository courseRepository,
            AttemptRepository attemptRepository,
            TeacherQuestionService teacherQuestionService
    ) {
        this.sessionService = sessionService;
        this.questionRepository = questionRepository;
        this.courseRepository = courseRepository;
        this.attemptRepository = attemptRepository;
        this.teacherQuestionService = teacherQuestionService;
    }

    @GetMapping("/api/v1/students/me/course/questions")
    public List<StudentCourseQuestionResponse> myCourseQuestions(HttpServletRequest request) {
        AppUser student = sessionService.currentStudent(request);
        if (student.getCourseId() == null) {
            return List.of();
        }
        if (courseRepository.findById(student.getCourseId()).isEmpty()) {
            return List.of();
        }
        Map<Long, Attempt> latestAttemptByQuestionId = new HashMap<>();
        for (Attempt attempt : attemptRepository.findAllByStudentIdLatestFirst(student.getId())) {
            if (attempt.getQuestion() != null && attempt.getQuestion().getId() != null) {
                latestAttemptByQuestionId.putIfAbsent(
                        attempt.getQuestion().getId(),
                        attempt
                );
            }
        }
        return questionRepository
                .findActiveForCourseForStudent(
                        student.getCourseId(),
                        student.getId()
                )
                .stream()
                .map(question -> StudentCourseQuestionResponse.from(
                        question,
                        latestAttemptByQuestionId.get(question.getId())
                ))
                .toList();
    }

    @GetMapping("/api/v1/teacher/courses/{courseId}/questions")
    public List<TeacherQuestionResponse> teacherCourseQuestions(
            @PathVariable Long courseId,
            HttpServletRequest request
    ) {
        AppUser teacher = sessionService.currentTeacher(request);
        return teacherQuestionService.listCourseQuestions(teacher, courseId);
    }

    @PostMapping("/api/v1/teacher/courses/{courseId}/questions")
    public ResponseEntity<TeacherQuestionResponse> createCourseQuestion(
            @PathVariable Long courseId,
            @Valid @RequestBody CreateQuestionRequest createRequest,
            HttpServletRequest request
    ) {
        AppUser teacher = sessionService.currentTeacher(request);
        TeacherQuestionResponse created = teacherQuestionService.createQuestion(
                teacher,
                courseId,
                createRequest
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }
}
