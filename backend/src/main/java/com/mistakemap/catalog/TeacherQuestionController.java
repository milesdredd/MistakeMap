package com.mistakemap.catalog;

import com.mistakemap.auth.AppUser;
import com.mistakemap.auth.DemoSessionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/teacher/questions")
public class TeacherQuestionController {

    private final DemoSessionService sessionService;
    private final TeacherQuestionService questionService;

    public TeacherQuestionController(
            DemoSessionService sessionService,
            TeacherQuestionService questionService
    ) {
        this.sessionService = sessionService;
        this.questionService = questionService;
    }

    @GetMapping
    public List<TeacherQuestionResponse> listQuestions(HttpServletRequest request) {
        AppUser teacher = sessionService.currentTeacher(request);
        return questionService.listQuestions(teacher);
    }

    @PostMapping
    public ResponseEntity<TeacherQuestionResponse> createQuestion(
            @Valid @RequestBody CreateQuestionRequest createRequest,
            HttpServletRequest request
    ) {
        AppUser teacher = sessionService.currentTeacher(request);
        TeacherQuestionResponse created = questionService.createQuestion(
                teacher,
                null,
                createRequest
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{questionId}/course")
    public TeacherQuestionResponse assignQuestionToCourse(
            @PathVariable Long questionId,
            @Valid @RequestBody AssignQuestionCourseRequest assignRequest,
            HttpServletRequest request
    ) {
        AppUser teacher = sessionService.currentTeacher(request);
        return questionService.assignQuestionToCourse(
                teacher,
                questionId,
                assignRequest.courseId()
        );
    }
}
