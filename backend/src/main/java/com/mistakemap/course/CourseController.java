package com.mistakemap.course;

import com.mistakemap.auth.DemoSessionService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/courses")
public class CourseController {

    private final DemoSessionService sessionService;
    private final CourseService courseService;

    public CourseController(
            DemoSessionService sessionService,
            CourseService courseService
    ) {
        this.sessionService = sessionService;
        this.courseService = courseService;
    }

    @GetMapping
    public List<CourseResponse> listCourses(HttpServletRequest request) {
        sessionService.currentUser(request);
        return courseService.listCourses();
    }
}
