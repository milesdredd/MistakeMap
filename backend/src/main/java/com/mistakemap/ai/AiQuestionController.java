package com.mistakemap.ai;

import com.mistakemap.auth.AppUser;
import com.mistakemap.auth.DemoSessionService;
import com.mistakemap.catalog.TeacherQuestionResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AiQuestionController {

    private final DemoSessionService sessionService;
    private final AiQuestionService aiQuestionService;

    public AiQuestionController(
            DemoSessionService sessionService,
            AiQuestionService aiQuestionService
    ) {
        this.sessionService = sessionService;
        this.aiQuestionService = aiQuestionService;
    }

    @PostMapping("/api/v1/teacher/courses/{courseId}/questions/{questionId}/ai-variant")
    public ResponseEntity<TeacherQuestionResponse> generateVariant(
            @PathVariable Long courseId,
            @PathVariable Long questionId,
            @Valid @RequestBody GenerateAiVariantRequest request,
            HttpServletRequest httpRequest
    ) {
        AppUser teacher = sessionService.currentTeacher(httpRequest);
        TeacherQuestionResponse created = aiQuestionService.generateVariant(
                teacher,
                courseId,
                questionId,
                request.studentId()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }
}
