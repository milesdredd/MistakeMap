package com.mistakemap.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class DemoAuthController {

    private final DemoSessionService sessionService;

    public DemoAuthController(DemoSessionService sessionService) {
        this.sessionService = sessionService;
    }

    @PostMapping("/demo-login")
    public StudentResponse demoLogin(
            @Valid @RequestBody DemoLoginRequest request,
            HttpServletRequest httpRequest
    ) {
        return StudentResponse.from(sessionService.login(httpRequest, request.username()));
    }

    @GetMapping("/me")
    public StudentResponse me(HttpServletRequest httpRequest) {
        return StudentResponse.from(sessionService.currentUser(httpRequest));
    }

    @PostMapping("/demo-logout")
    public ResponseEntity<Void> logout(HttpServletRequest httpRequest) {
        sessionService.logout(httpRequest);
        return ResponseEntity.noContent().build();
    }
}
