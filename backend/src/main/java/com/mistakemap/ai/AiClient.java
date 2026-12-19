package com.mistakemap.ai;

import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

@Component
public class AiClient {

    private final RestClient restClient;
    private final AiProperties properties;

    public AiClient(RestClient aiRestClient, AiProperties properties) {
        this.restClient = aiRestClient;
        this.properties = properties;
    }

    public boolean isConfigured() {
        return properties.apiKey() != null && !properties.apiKey().isBlank();
    }

    public String chat(String systemPrompt, String userPrompt) {
        if (!isConfigured()) {
            throw new AiException(503, "AI_API_KEY is not configured", null);
        }
        AiDtos.ChatRequest request = new AiDtos.ChatRequest(
                properties.model(),
                List.of(
                        new AiDtos.ChatMessage("system", systemPrompt),
                        new AiDtos.ChatMessage("user", userPrompt)
                ),
                0.4
        );
        try {
            AiDtos.ChatResponse response = restClient.post()
                    .uri("/chat/completions")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.apiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(AiDtos.ChatResponse.class);
            if (response == null
                    || response.choices() == null
                    || response.choices().isEmpty()
                    || response.choices().get(0).message() == null
                    || response.choices().get(0).message().content() == null) {
                throw new AiException(502, "AI provider returned an empty response", null);
            }
            return response.choices().get(0).message().content();
        } catch (RestClientResponseException exception) {
            throw new AiException(
                    502,
                    "AI provider request failed with status "
                            + exception.getStatusCode().value(),
                    exception
            );
        } catch (AiException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw new AiException(502, "AI provider is unavailable", exception);
        }
    }
}
