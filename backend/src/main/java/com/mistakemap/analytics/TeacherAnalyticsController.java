package com.mistakemap.analytics;

import com.mistakemap.auth.AppUser;
import com.mistakemap.auth.DemoSessionService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/teacher/analytics")
public class TeacherAnalyticsController {

    private final DemoSessionService sessionService;
    private final TeacherAnalyticsService analyticsService;

    public TeacherAnalyticsController(
            DemoSessionService sessionService,
            TeacherAnalyticsService analyticsService
    ) {
        this.sessionService = sessionService;
        this.analyticsService = analyticsService;
    }

    @GetMapping("/misconceptions")
    public TeacherAnalyticsResponse misconceptionAnalytics(
            @RequestParam(required = false) String topic,
            @RequestParam(required = false) String exam,
            HttpServletRequest httpRequest
    ) {
        AppUser teacher = sessionService.currentTeacher(httpRequest);
        return analyticsService.getMisconceptionAnalytics(teacher, topic, exam);
    }
}
