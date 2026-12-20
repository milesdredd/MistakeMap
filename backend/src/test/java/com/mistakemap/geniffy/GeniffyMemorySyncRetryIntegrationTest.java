package com.mistakemap.geniffy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "geniffy.sync.scheduler-enabled=false")
@AutoConfigureMockMvc
class GeniffyMemorySyncRetryIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine")
            .withDatabaseName("mistakemap")
            .withUsername("mistakemap")
            .withPassword("mistakemap");

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private GeniffyMemorySyncRepository syncRepository;

    @Autowired
    private GeniffyMemoryService memoryService;

    @MockitoBean
    private GeniffyClient geniffyClient;

    @Test
    void schedulerRetriesPendingWriteWithStableExternalIdUntilSynced() throws Exception {
        MockHttpSession session = login();

        when(geniffyClient.addMemory(anyString(), any()))
                .thenThrow(new GeniffyException(
                        503,
                        "req_scheduler",
                        "Geniffy request failed with status 503",
                        null
                ))
                .thenReturn(new GeniffyDtos.SourceResponse(null));

        long attemptId = submitWrongAttempt(session);
        long misconceptionId = jdbcTemplate.queryForObject(
                "SELECT id FROM student_misconception WHERE attempt_id = ?",
                Long.class,
                attemptId
        );
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM geniffy_memory_sync WHERE misconception_id = ?",
                Long.class,
                misconceptionId
        )).isZero();

        mockMvc.perform(post("/api/v1/attempts/{id}/confirm-analysis", attemptId)
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"confirmedMisconceptionKey":"arithmetic.denominator_addition"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.status").value("CONFIRMED"));

        assertThat(syncStatus(misconceptionId)).isEqualTo("PENDING");
        assertThat(syncAttemptCount(misconceptionId)).isEqualTo(1);
        assertThat(syncRepository.findRetryableIds(
                GeniffyMemorySyncStatus.PENDING,
                GeniffyMemoryService.MAX_SYNC_ATTEMPTS,
                PageRequest.of(0, 25)
        )).contains(misconceptionId);

        new GeniffyMemorySyncScheduler(syncRepository, memoryService)
                .retryPendingWrites();

        assertThat(syncStatus(misconceptionId)).isEqualTo("SYNCED");
        assertThat(syncAttemptCount(misconceptionId)).isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT confirmation_state FROM student_misconception WHERE attempt_id = ?",
                String.class,
                attemptId
        )).isEqualTo("CONFIRMED");

        ArgumentCaptor<GeniffyDtos.AddMemoryRequest> requestCaptor =
                ArgumentCaptor.forClass(GeniffyDtos.AddMemoryRequest.class);
        verify(geniffyClient, times(2)).addMemory(anyString(), requestCaptor.capture());
        assertThat(requestCaptor.getAllValues())
                .extracting(GeniffyDtos.AddMemoryRequest::externalId)
                .containsOnly("confirmed-misconception-" + misconceptionId);
    }

    private MockHttpSession login() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/demo-login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"demo_student_1"}
                                """))
                .andExpect(status().isOk())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private long submitWrongAttempt(MockHttpSession session) throws Exception {
        long questionId = jdbcTemplate.queryForObject(
                "SELECT id FROM question WHERE external_key = 'fractions-denominator-addition'",
                Long.class
        );
        MvcResult result = mockMvc.perform(post("/api/v1/attempts")
                        .session(session)
                        .header("Idempotency-Key", "b6-scheduler-retry")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "questionId": %d,
                                  "answer": "2/5",
                                  "reasoning": "private reasoning text",
                                  "confidence": 4,
                                  "timeTakenSeconds": 42
                                }
                                """.formatted(questionId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.correct").value(false))
                .andReturn();
        Number attemptId = JsonPath.read(
                result.getResponse().getContentAsString(),
                "$.id"
        );
        return attemptId.longValue();
    }

    private String syncStatus(long misconceptionId) {
        return jdbcTemplate.queryForObject(
                "SELECT status FROM geniffy_memory_sync WHERE misconception_id = ?",
                String.class,
                misconceptionId
        );
    }

    private int syncAttemptCount(long misconceptionId) {
        return jdbcTemplate.queryForObject(
                "SELECT attempt_count FROM geniffy_memory_sync WHERE misconception_id = ?",
                Integer.class,
                misconceptionId
        );
    }
}
