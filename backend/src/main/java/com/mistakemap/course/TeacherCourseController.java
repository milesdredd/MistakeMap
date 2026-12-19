package com.mistakemap.course;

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
@RequestMapping("/api/v1/teacher/courses")
public class TeacherCourseController {

    private final DemoSessionService sessionService;
    private final CourseService courseService;

    public TeacherCourseController(
            DemoSessionService sessionService,
            CourseService courseService
    ) {
        this.sessionService = sessionService;
        this.courseService = courseService;
    }

    @GetMapping
    public List<CourseResponse> listCourses(HttpServletRequest request) {
        AppUser teacher = sessionService.currentTeacher(request);
        return courseService.listTeacherCourses(teacher);
    }

    @PostMapping
    public ResponseEntity<CourseResponse> createCourse(
            @Valid @RequestBody CreateCourseRequest createRequest,
            HttpServletRequest request
    ) {
        AppUser teacher = sessionService.currentTeacher(request);
        CourseResponse created = courseService.createCourse(teacher, createRequest);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{courseId}")
    public CourseResponse updateCourse(
            @PathVariable Long courseId,
            @Valid @RequestBody CreateCourseRequest updateRequest,
            HttpServletRequest request
    ) {
        AppUser teacher = sessionService.currentTeacher(request);
        return courseService.updateCourse(teacher, courseId, updateRequest);
    }
}
