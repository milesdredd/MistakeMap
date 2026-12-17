package com.mistakemap.geniffy;

import com.mistakemap.config.GeniffyProperties;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

@Component
public class GeniffyClient {

    private static final String SPACE_HEADER = "X-Geniffy-Space";

    private final RestClient restClient;
    private final GeniffyProperties properties;

    public GeniffyClient(RestClient geniffyRestClient, GeniffyProperties properties) {
        this.restClient = geniffyRestClient;
        this.properties = properties;
    }

    public GeniffyDtos.SourceResponse addMemory(
            String space,
            GeniffyDtos.AddMemoryRequest request
    ) {
        requireApiKey();
        return execute(() -> restClient.post()
                .uri("/v1/memories")
                .header(HttpHeaders.AUTHORIZATION, bearerToken())
                .header(SPACE_HEADER, requireSpace(space))
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(GeniffyDtos.SourceResponse.class));
    }

    public GeniffyDtos.BriefingResponse briefing(
            String space,
            GeniffyDtos.BriefingRequest request
    ) {
        requireApiKey();
        return execute(() -> restClient.post()
                .uri("/v1/briefing")
                .header(HttpHeaders.AUTHORIZATION, bearerToken())
                .header(SPACE_HEADER, requireSpace(space))
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(GeniffyDtos.BriefingResponse.class));
    }

    public void forgetSpace(String space) {
        requireApiKey();
        execute(() -> restClient.delete()
                .uri("/v1/spaces/{space}", requireSpace(space))
                .header(HttpHeaders.AUTHORIZATION, bearerToken())
                .retrieve()
                .toBodilessEntity());
    }

    private void requireApiKey() {
        if (properties.apiKey() == null || properties.apiKey().isBlank()) {
            throw new IllegalStateException("GENIFFY_API_KEY is not configured");
        }
    }

    private String bearerToken() {
        return "Bearer " + properties.apiKey();
    }

    private String requireSpace(String space) {
        if (space == null || space.isBlank()) {
            throw new IllegalArgumentException("A Geniffy space name is required");
        }
        return space;
    }

    private <T> T execute(java.util.function.Supplier<T> call) {
        try {
            return call.get();
        } catch (RestClientResponseException ex) {
            String requestId = ex.getResponseHeaders() == null
                    ? null
                    : ex.getResponseHeaders().getFirst("X-Request-ID");
            throw new GeniffyException(
                    ex.getStatusCode().value(),
                    requestId,
                    "Geniffy request failed with status " + ex.getStatusCode().value(),
                    ex
            );
        }
    }
}
