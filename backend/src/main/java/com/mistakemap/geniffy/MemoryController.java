package com.mistakemap.geniffy;

import com.mistakemap.auth.AppUser;
import com.mistakemap.auth.DemoSessionService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/memory")
public class MemoryController {

    private final DemoSessionService sessionService;
    private final GeniffyMemoryService memoryService;

    public MemoryController(
            DemoSessionService sessionService,
            GeniffyMemoryService memoryService
    ) {
        this.sessionService = sessionService;
        this.memoryService = memoryService;
    }

    @GetMapping("/briefing")
    public MemoryBriefingResponse briefing(HttpServletRequest httpRequest) {
        AppUser student = sessionService.currentStudent(httpRequest);
        return memoryService.recall(student);
    }
}
