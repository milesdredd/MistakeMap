package com.mistakemap.performance;

import com.mistakemap.auth.AppUser;
import com.mistakemap.auth.DemoSessionService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/students/me/performance")
public class StudentPerformanceController {

    private final DemoSessionService sessionService;
    private final StudentPerformanceService performanceService;

    public StudentPerformanceController(
            DemoSessionService sessionService,
            StudentPerformanceService performanceService
    ) {
        this.sessionService = sessionService;
        this.performanceService = performanceService;
    }

    @GetMapping
    public StudentPerformanceResponse myPerformance(HttpServletRequest request) {
        AppUser student = sessionService.currentStudent(request);
        return performanceService.describe(student);
    }
}
