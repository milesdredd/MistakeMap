package com.mistakemap.ai;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

public final class AiDtos {

    private AiDtos() {
    }

    public record ChatMessage(String role, String content) {
    }

    public record ChatRequest(
            String model,
            List<ChatMessage> messages,
            double temperature
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ChatResponse(List<Choice> choices) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Choice(ChatMessage message) {
    }
}
