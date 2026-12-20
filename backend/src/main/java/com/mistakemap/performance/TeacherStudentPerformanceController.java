package com.mistakemap.performance;

import com.mistakemap.auth.AppUser;
import com.mistakemap.auth.DemoSessionService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/teacher/students")
public class TeacherStudentPerformanceController {

    private final DemoSessionService sessionService;
    private final StudentPerformanceService performanceService;

    public TeacherStudentPerformanceController(
            DemoSessionService sessionService,
            StudentPerformanceService performanceService
    ) {
        this.sessionService = sessionService;
        this.performanceService = performanceService;
    }

    @GetMapping
    public List<StudentPerformanceResponse> listStudents(
            @RequestParam(required = false) Long courseId,
            HttpServletRequest request
    ) {
        AppUser teacher = sessionService.currentTeacher(request);
        return performanceService.describeAllStudents(teacher, courseId);
    }

    @GetMapping("/{studentId}/performance")
    public StudentPerformanceResponse studentPerformance(
            @PathVariable Long studentId,
            HttpServletRequest request
    ) {
        AppUser teacher = sessionService.currentTeacher(request);
        return performanceService.describeStudentForTeacher(teacher, studentId);
    }
}
