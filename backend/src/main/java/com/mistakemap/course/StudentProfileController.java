package com.mistakemap.course;

import com.mistakemap.auth.AppUser;
import com.mistakemap.auth.DemoSessionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/students/me")
public class StudentProfileController {

    private final DemoSessionService sessionService;
    private final CourseService courseService;

    public StudentProfileController(
            DemoSessionService sessionService,
            CourseService courseService
    ) {
        this.sessionService = sessionService;
        this.courseService = courseService;
    }

    @GetMapping("/profile")
    public StudentProfileResponse profile(HttpServletRequest request) {
        AppUser student = sessionService.currentStudent(request);
        return courseService.getProfile(student);
    }

    @PutMapping("/course")
    public StudentProfileResponse assignCourse(
            @Valid @RequestBody AssignCourseRequest assignRequest,
            HttpServletRequest request
    ) {
        AppUser student = sessionService.currentStudent(request);
        return courseService.assignCourse(student, assignRequest.courseId());
    }
}
