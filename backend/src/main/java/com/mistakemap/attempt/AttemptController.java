package com.mistakemap.attempt;

import com.mistakemap.auth.AppUser;
import com.mistakemap.auth.DemoSessionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/attempts")
public class AttemptController {

    private final AttemptService attemptService;
    private final DemoSessionService sessionService;

    public AttemptController(
            AttemptService attemptService,
            DemoSessionService sessionService
    ) {
        this.attemptService = attemptService;
        this.sessionService = sessionService;
    }

    @PostMapping
    public ResponseEntity<AttemptResponse> submitAttempt(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody SubmitAttemptRequest request,
            HttpServletRequest httpRequest
    ) {
        AppUser student = sessionService.currentStudent(httpRequest);
        AttemptService.SubmissionResult result = attemptService.submit(
                student,
                request,
                idempotencyKey
        );
        HttpStatus status = result.created() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(result.response());
    }

    @GetMapping("/{attemptId}")
    public AttemptResponse getAttempt(
            @PathVariable Long attemptId,
            HttpServletRequest httpRequest
    ) {
        AppUser student = sessionService.currentStudent(httpRequest);
        return attemptService.getAttempt(student, attemptId);
    }

    @PostMapping("/{attemptId}/confirm-analysis")
    public AttemptResponse confirmAnalysis(
            @PathVariable Long attemptId,
            @Valid @RequestBody ConfirmAnalysisRequest request,
            HttpServletRequest httpRequest
    ) {
        AppUser student = sessionService.currentStudent(httpRequest);
        return attemptService.confirmAnalysis(student, attemptId, request);
    }
}
