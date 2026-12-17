package com.mistakemap.geniffy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.mistakemap.config.GeniffyProperties;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class GeniffyClientContractTest {

    private static final String BASE_URL = "https://api.geniffy.test";

    private MockRestServiceServer server;
    private GeniffyClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
        server = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();
        client = new GeniffyClient(
                restClient,
                new GeniffyProperties(BASE_URL, "test-key", 5)
        );
    }

    @Test
    void addMemoryUsesDocumentedEndpointSpaceHeaderAndIdempotencyFields() {
        server.expect(requestTo(BASE_URL + "/v1/memories"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer test-key"))
                .andExpect(header("X-Geniffy-Space", "student_1"))
                .andExpect(content().json("""
                        {
                          "text": "Student added denominators when adding 1/2 + 1/3.",
                          "title": "Attempt attempt-1",
                          "said_at": "2026-12-17",
                          "external_id": "attempt-1",
                          "labels": {"kind": "attempt", "student": "1"}
                        }
                        """, true))
                .andRespond(withStatus(HttpStatus.CREATED)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("""
                                {
                                  "source": {
                                    "id": "src_123",
                                    "kind": "note",
                                    "title": "Attempt attempt-1",
                                    "status": "reading",
                                    "external_id": "attempt-1"
                                  }
                                }
                                """));

        GeniffyDtos.SourceResponse response = client.addMemory(
                "student_1",
                new GeniffyDtos.AddMemoryRequest(
                        "Student added denominators when adding 1/2 + 1/3.",
                        "Attempt attempt-1",
                        "2026-12-17",
                        "attempt-1",
                        Map.of("kind", "attempt", "student", "1")
                )
        );

        assertThat(response.source().id()).isEqualTo("src_123");
        assertThat(response.source().status()).isEqualTo("reading");
        assertThat(response.source().externalId()).isEqualTo("attempt-1");
        server.verify();
    }

    @Test
    void briefingUsesDocumentedEndpointAndParsesMemories() {
        server.expect(requestTo(BASE_URL + "/v1/briefing"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer test-key"))
                .andExpect(header("X-Geniffy-Space", "student_1"))
                .andExpect(content().json("""
                        {
                          "cue": "Choose a fractions practice question.",
                          "project": "mistakemap",
                          "budget_chars": 4000
                        }
                        """, true))
                .andRespond(withSuccess("""
                        {
                          "briefing": "Student added the denominators of 1/2 and 1/3.",
                          "memories": [
                            {
                              "id": 42,
                              "text": "Student added denominators.",
                              "kind": "detail",
                              "status": "current"
                            }
                          ],
                          "cursor": 7
                        }
                        """, MediaType.APPLICATION_JSON));

        GeniffyDtos.BriefingResponse response = client.briefing(
                "student_1",
                new GeniffyDtos.BriefingRequest(
                        "Choose a fractions practice question.",
                        "mistakemap",
                        4000
                )
        );

        assertThat(response.briefing()).contains("added the denominators");
        assertThat(response.memories()).containsExactly(
                new GeniffyDtos.GeniffyMemory(42L, "Student added denominators.", "detail", "current")
        );
        assertThat(response.cursor()).isEqualTo(7);
        server.verify();
    }

    @Test
    void forgetSpaceUsesDocumentedSpaceDeleteEndpoint() {
        server.expect(requestTo(BASE_URL + "/v1/spaces/student_1"))
                .andExpect(method(HttpMethod.DELETE))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer test-key"))
                .andRespond(withSuccess());

        client.forgetSpace("student_1");

        server.verify();
    }

    @Test
    void failedRequestMapsStatusAndRequestIdIntoGeniffyException() {
        server.expect(requestTo(BASE_URL + "/v1/briefing"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED)
                        .header("X-Request-ID", "req_abc123")
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("""
                                {
                                  "error": {
                                    "code": "bad_key",
                                    "message": "The API key was refused."
                                  }
                                }
                                """));

        assertThatThrownBy(() -> client.briefing(
                "student_1",
                new GeniffyDtos.BriefingRequest("Choose a question.", null, null)
        ))
                .isInstanceOf(GeniffyException.class)
                .satisfies(error -> {
                    GeniffyException geniffyError = (GeniffyException) error;
                    assertThat(geniffyError.getStatusCode()).isEqualTo(401);
                    assertThat(geniffyError.getRequestId()).isEqualTo("req_abc123");
                });
        server.verify();
    }

    @Test
    void blankSpaceIsRejectedBeforeMakingARequest() {
        assertThatThrownBy(() -> client.addMemory(
                " ",
                new GeniffyDtos.AddMemoryRequest("text", "title", null, "attempt-1", Map.of())
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("space");
        server.verify();
    }

    @Test
    void missingApiKeyIsRejectedBeforeMakingARequest() {
        GeniffyClient unconfigured = new GeniffyClient(
                RestClient.builder().baseUrl(BASE_URL).build(),
                new GeniffyProperties(BASE_URL, "", 5)
        );

        assertThatThrownBy(() -> unconfigured.briefing(
                "student_1",
                new GeniffyDtos.BriefingRequest("cue", null, null)
        ))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("GENIFFY_API_KEY");
    }
}
