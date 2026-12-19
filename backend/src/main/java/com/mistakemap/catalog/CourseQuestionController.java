package com.mistakemap.catalog;

import com.mistakemap.auth.AppUser;
import com.mistakemap.auth.DemoSessionService;
import com.mistakemap.course.Course;
import com.mistakemap.course.CourseRepository;
import com.mistakemap.web.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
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
    private final TeacherQuestionService teacherQuestionService;

    public CourseQuestionController(
            DemoSessionService sessionService,
            QuestionRepository questionRepository,
            CourseRepository courseRepository,
            TeacherQuestionService teacherQuestionService
    ) {
        this.sessionService = sessionService;
        this.questionRepository = questionRepository;
        this.courseRepository = courseRepository;
        this.teacherQuestionService = teacherQuestionService;
    }

    @GetMapping("/api/v1/students/me/course/questions")
    public List<QuestionSummary> myCourseQuestions(HttpServletRequest request) {
        AppUser student = sessionService.currentStudent(request);
        if (student.getCourseId() == null) {
            return List.of();
        }
        Course course = courseRepository.findById(student.getCourseId()).orElse(null);
        if (course == null) {
            return List.of();
        }
        return questionRepository
                .findActiveForCourse(course.getId(), course.getExam())
                .stream()
                .map(QuestionSummary::from)
                .toList();
    }

    @GetMapping("/api/v1/teacher/courses/{courseId}/questions")
    public List<TeacherQuestionResponse> teacherCourseQuestions(
            @PathVariable Long courseId,
            HttpServletRequest request
    ) {
        sessionService.currentTeacher(request);
        Course course = requireCourse(courseId);
        return questionRepository
                .findActiveForCourse(course.getId(), course.getExam())
                .stream()
                .map(TeacherQuestionResponse::from)
                .toList();
    }

    @PostMapping("/api/v1/teacher/courses/{courseId}/questions")
    public ResponseEntity<TeacherQuestionResponse> createCourseQuestion(
            @PathVariable Long courseId,
            @Valid @RequestBody CreateQuestionRequest createRequest,
            HttpServletRequest request
    ) {
        AppUser teacher = sessionService.currentTeacher(request);
        requireCourse(courseId);
        TeacherQuestionResponse created = teacherQuestionService.createQuestion(
                teacher,
                courseId,
                createRequest
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    private Course requireCourse(Long courseId) {
        return courseRepository.findById(courseId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "Course not found"
                ));
    }
}
