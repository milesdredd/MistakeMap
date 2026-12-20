package com.mistakemap.geniffy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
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
class GeniffyMemoryWorkflowIntegrationTest {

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

    @MockitoBean
    private GeniffyClient geniffyClient;

    @BeforeEach
    void resetGeniffyClient() {
        reset(geniffyClient);
    }

    @Test
    void confirmedMisconceptionWritesOneDeterministicMemory() throws Exception {
        MockHttpSession session = login("demo_student_1");
        long studentId = studentId("demo_student_1");
        verifyNoInteractions(geniffyClient);
        long attemptId = submitWrongAttempt(session, "b3-confirm-once");
        long misconceptionId = misconceptionId(attemptId);
        verify(geniffyClient, times(0)).addMemory(anyString(), any());
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM geniffy_memory_sync WHERE misconception_id = ?",
                Long.class,
                misconceptionId
        )).isZero();

        confirm(session, attemptId, "arithmetic.denominator_addition")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.status").value("CONFIRMED"));

        ArgumentCaptor<String> spaceCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<GeniffyDtos.AddMemoryRequest> requestCaptor =
                ArgumentCaptor.forClass(GeniffyDtos.AddMemoryRequest.class);
        verify(geniffyClient, times(1)).addMemory(
                spaceCaptor.capture(),
                requestCaptor.capture()
        );

        assertThat(spaceCaptor.getValue()).isEqualTo("student_" + studentId);

        GeniffyDtos.AddMemoryRequest request = requestCaptor.getValue();
        assertThat(request.externalId()).isEqualTo("confirmed-misconception-" + misconceptionId);
        assertThat(request.title()).isEqualTo("Confirmed misconception: Denominator addition");
        assertThat(request.text())
                .contains("arithmetic.denominator_addition")
                .contains("Denominator addition")
                .contains("1/2 + 1/3")
                .doesNotContain("demo_student_1")
                .doesNotContain("private reasoning text");
        assertThat(request.saidAt()).matches("\\d{4}-\\d{2}-\\d{2}");
        assertThat(request.labels())
                .containsEntry("kind", "confirmed_misconception")
                .containsEntry("misconception", "arithmetic.denominator_addition")
                .containsEntry("question", "fractions-denominator-addition")
                .containsEntry("exam", "JEE_ADVANCED")
                .containsEntry("topic", "Arithmetic");

        assertThat(syncStatus(misconceptionId)).isEqualTo("SYNCED");
        assertThat(syncAttemptCount(misconceptionId)).isEqualTo(1);
        assertThat(syncErrorCode(misconceptionId)).isNull();

        confirm(session, attemptId, "arithmetic.denominator_addition")
                .andExpect(status().isOk());
        verify(geniffyClient, times(1)).addMemory(anyString(), any());

        confirm(session, attemptId, "arithmetic.common_denominator_error")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.analysis.confirmed.key")
                        .value("arithmetic.common_denominator_error"))
                .andExpect(jsonPath("$.analysis.corrected").value(true));
        verify(geniffyClient, times(2)).addMemory(anyString(), any());
    }

    @Test
    void proposedMisconceptionWritesMemoryOnlyAfterStudentAccepts() throws Exception {
        MockHttpSession session = login("demo_student_1");

        long attemptId = submitWrongAttempt(session, "b3-unconfirmed");
        verify(geniffyClient, times(0)).addMemory(anyString(), any());
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM geniffy_memory_sync sync
                JOIN student_misconception sm ON sm.id = sync.misconception_id
                JOIN attempt a ON a.id = sm.attempt_id
                WHERE a.idempotency_key = 'b3-unconfirmed'
                """, Long.class)).isZero();

        confirm(session, attemptId, "arithmetic.denominator_addition")
                .andExpect(status().isOk());
        verify(geniffyClient, times(1)).addMemory(anyString(), any());
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM geniffy_memory_sync sync
                JOIN student_misconception sm ON sm.id = sync.misconception_id
                JOIN attempt a ON a.id = sm.attempt_id
                WHERE a.idempotency_key = 'b3-unconfirmed'
                  AND sync.status = 'SYNCED'
                """, Long.class)).isEqualTo(1);

        MvcResult correct = mockMvc.perform(post("/api/v1/attempts")
                        .session(session)
                        .header("Idempotency-Key", "b3-correct")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(submitPayload(fractionsQuestionId(), "5/6")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.correct").value(true))
                .andReturn();
        long correctAttemptId = jsonLong(correct.getResponse().getContentAsString(), "$.id");

        confirm(session, correctAttemptId, "arithmetic.denominator_addition")
                .andExpect(status().isConflict());
        verify(geniffyClient, times(1)).addMemory(anyString(), any());
    }

    @Test
    void eachStudentUsesTheirOwnIsolatedSpace() throws Exception {
        MockHttpSession firstStudent = login("demo_student_1");
        MockHttpSession secondStudent = login("demo_student_2");
        long firstStudentId = studentId("demo_student_1");
        long secondStudentId = studentId("demo_student_2");

        long firstAttemptId = submitWrongAttempt(firstStudent, "b3-space-student-1");
        confirm(firstStudent, firstAttemptId, "arithmetic.denominator_addition")
                .andExpect(status().isOk());

        long secondAttemptId = submitWrongAttempt(secondStudent, "b3-space-student-2");
        confirm(secondStudent, secondAttemptId, "arithmetic.denominator_addition")
                .andExpect(status().isOk());

        verify(geniffyClient, times(1)).addMemory(eq("student_" + firstStudentId), any());
        verify(geniffyClient, times(1)).addMemory(eq("student_" + secondStudentId), any());
        verify(geniffyClient, times(2)).addMemory(anyString(), any());
    }

    @Test
    void geniffyFailureDoesNotUndoCommittedLocalConfirmation() throws Exception {
        MockHttpSession session = login("demo_student_1");
        doThrow(new GeniffyException(503, "req_123", "Geniffy request failed with status 503", null))
                .when(geniffyClient)
                .addMemory(anyString(), any());

        long attemptId = submitWrongAttempt(session, "b3-outage");
        verify(geniffyClient, times(0)).addMemory(anyString(), any());

        confirm(session, attemptId, "arithmetic.denominator_addition")
                .andExpect(status().isOk());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT confirmation_state FROM student_misconception WHERE attempt_id = ?",
                String.class,
                attemptId
        )).isEqualTo("CONFIRMED");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT confirmed_misconception_key FROM student_misconception WHERE attempt_id = ?",
                String.class,
                attemptId
        )).isEqualTo("arithmetic.denominator_addition");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM mastery_event WHERE attempt_id = ?",
                Long.class,
                attemptId
        )).isEqualTo(1);
        assertThat(syncStatus(misconceptionId(attemptId))).isEqualTo("PENDING");
        assertThat(syncAttemptCount(misconceptionId(attemptId))).isEqualTo(1);
        assertThat(syncErrorCode(misconceptionId(attemptId))).isEqualTo("HTTP_503");
        verify(geniffyClient, times(1)).addMemory(anyString(), any());
    }

    @Test
    void failedWriteIsRetriedWithStableExternalIdAndBecomesSynced() throws Exception {
        MockHttpSession session = login("demo_student_1");

        when(geniffyClient.addMemory(anyString(), any()))
                .thenThrow(new GeniffyException(
                        503,
                        "req_retry",
                        "Geniffy request failed with status 503",
                        null
                ))
                .thenReturn(new GeniffyDtos.SourceResponse(null));

        long attemptId = submitWrongAttempt(session, "b6-retry-success");
        long misconceptionId = misconceptionId(attemptId);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM geniffy_memory_sync WHERE misconception_id = ?",
                Long.class,
                misconceptionId
        )).isZero();

        confirm(session, attemptId, "arithmetic.denominator_addition")
                .andExpect(status().isOk());
        assertThat(syncStatus(misconceptionId)).isEqualTo("PENDING");
        assertThat(syncAttemptCount(misconceptionId)).isEqualTo(1);

        confirm(session, attemptId, "arithmetic.denominator_addition")
                .andExpect(status().isOk());
        assertThat(syncStatus(misconceptionId)).isEqualTo("SYNCED");
        assertThat(syncAttemptCount(misconceptionId)).isEqualTo(2);
        assertThat(syncErrorCode(misconceptionId)).isNull();

        ArgumentCaptor<GeniffyDtos.AddMemoryRequest> requestCaptor =
                ArgumentCaptor.forClass(GeniffyDtos.AddMemoryRequest.class);
        verify(geniffyClient, times(2)).addMemory(anyString(), requestCaptor.capture());
        assertThat(requestCaptor.getAllValues())
                .extracting(GeniffyDtos.AddMemoryRequest::externalId)
                .containsOnly("confirmed-misconception-" + misconceptionId);

        confirm(session, attemptId, "arithmetic.denominator_addition")
                .andExpect(status().isOk());
        verify(geniffyClient, times(2)).addMemory(anyString(), any());
    }

    @Test
    void repeatedFailedRetriesAreBoundedAndLeaveLocalConfirmationIntact() throws Exception {
        MockHttpSession session = login("demo_student_1");

        when(geniffyClient.addMemory(anyString(), any()))
                .thenThrow(new GeniffyException(
                        503,
                        "req_down",
                        "Geniffy request failed with status 503",
                        null
                ));

        long attemptId = submitWrongAttempt(session, "b6-retry-exhausted");
        long misconceptionId = misconceptionId(attemptId);

        for (int attempt = 1; attempt <= GeniffyMemoryService.MAX_SYNC_ATTEMPTS; attempt++) {
            confirm(session, attemptId, "arithmetic.denominator_addition")
                    .andExpect(status().isOk());
            assertThat(syncAttemptCount(misconceptionId)).isEqualTo(attempt);
        }

        assertThat(syncStatus(misconceptionId)).isEqualTo("FAILED");
        assertThat(syncAttemptCount(misconceptionId))
                .isEqualTo(GeniffyMemoryService.MAX_SYNC_ATTEMPTS);
        assertThat(syncErrorCode(misconceptionId)).isEqualTo("HTTP_503");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT confirmation_state FROM student_misconception WHERE attempt_id = ?",
                String.class,
                attemptId
        )).isEqualTo("CONFIRMED");

        confirm(session, attemptId, "arithmetic.denominator_addition")
                .andExpect(status().isOk());
        verify(geniffyClient, times(GeniffyMemoryService.MAX_SYNC_ATTEMPTS))
                .addMemory(anyString(), any());
    }

    @Test
    void malformedRecallReturnsEmptyBriefingWithoutLeakingIdentifiers() throws Exception {
        MockHttpSession session = login("demo_student_1");
        long studentId = studentId("demo_student_1");

        when(geniffyClient.briefing(eq("student_" + studentId), any()))
                .thenReturn(new GeniffyDtos.BriefingResponse(
                        null,
                        java.util.Arrays.asList(
                                null,
                                new GeniffyDtos.GeniffyMemory(
                                        7L,
                                        null,
                                        "detail",
                                        "current"
                                ),
                                new GeniffyDtos.GeniffyMemory(
                                        8L,
                                        "   ",
                                        "detail",
                                        "current"
                                )
                        ),
                        null
                ))
                .thenReturn(null);

        mockMvc.perform(get("/api/v1/memory/briefing").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.briefing").value(""))
                .andExpect(jsonPath("$.memories.length()").value(0))
                .andExpect(jsonPath("$.memories[0].id").doesNotExist())
                .andExpect(jsonPath("$.space").doesNotExist());

        mockMvc.perform(get("/api/v1/memory/briefing").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.briefing").value(""))
                .andExpect(jsonPath("$.memories.length()").value(0))
                .andExpect(jsonPath("$.studentId").doesNotExist());
    }

    @Test
    void recallUsesAuthenticatedStudentSpaceAndHidesInternalIdentifiers() throws Exception {
        MockHttpSession firstStudent = login("demo_student_1");
        MockHttpSession secondStudent = login("demo_student_2");
        long firstStudentId = studentId("demo_student_1");
        long secondStudentId = studentId("demo_student_2");

        when(geniffyClient.briefing(eq("student_" + firstStudentId), any()))
                .thenReturn(new GeniffyDtos.BriefingResponse(
                        "Focus on fraction misconceptions.",
                        List.of(new GeniffyDtos.GeniffyMemory(
                                42L,
                                "Student added denominators.",
                                "detail",
                                "current"
                        )),
                        7
                ));
        when(geniffyClient.briefing(eq("student_" + secondStudentId), any()))
                .thenReturn(new GeniffyDtos.BriefingResponse(
                        "Second student briefing.",
                        List.of(),
                        null
                ));

        mockMvc.perform(get("/api/v1/memory/briefing").session(firstStudent))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.briefing").value("Focus on fraction misconceptions."))
                .andExpect(jsonPath("$.memories.length()").value(1))
                .andExpect(jsonPath("$.memories[0].text")
                        .value("Student added denominators."))
                .andExpect(jsonPath("$.memories[0].kind").value("detail"))
                .andExpect(jsonPath("$.memories[0].status").value("current"))
                .andExpect(jsonPath("$.memories[0].id").doesNotExist())
                .andExpect(jsonPath("$.space").doesNotExist())
                .andExpect(jsonPath("$.studentId").doesNotExist());

        ArgumentCaptor<GeniffyDtos.BriefingRequest> requestCaptor =
                ArgumentCaptor.forClass(GeniffyDtos.BriefingRequest.class);
        verify(geniffyClient).briefing(eq("student_" + firstStudentId), requestCaptor.capture());
        GeniffyDtos.BriefingRequest request = requestCaptor.getValue();
        assertThat(request.cue()).isEqualTo(GeniffyMemoryService.BRIEFING_CUE);
        assertThat(request.project()).isEqualTo(GeniffyMemoryService.BRIEFING_PROJECT);
        assertThat(request.budgetChars())
                .isEqualTo(GeniffyMemoryService.BRIEFING_BUDGET_CHARS)
                .isBetween(1, 4000);

        mockMvc.perform(get("/api/v1/memory/briefing")
                        .param("space", "student_" + firstStudentId)
                        .param("studentId", Long.toString(firstStudentId))
                        .session(secondStudent))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.briefing").value("Second student briefing."));
        verify(geniffyClient).briefing(eq("student_" + secondStudentId), any());
        verify(geniffyClient, times(2)).briefing(anyString(), any());
    }

    @Test
    void recallFailureReturnsGeneric503WithoutLeakingDetails() throws Exception {
        MockHttpSession session = login("demo_student_1");
        doThrow(new GeniffyException(
                500,
                "req_999",
                "sensitive upstream detail for student_1",
                null
        ))
                .doThrow(new IllegalStateException("GENIFFY_API_KEY is not configured"))
                .when(geniffyClient)
                .briefing(anyString(), any());

        String firstBody = mockMvc.perform(get("/api/v1/memory/briefing").session(session))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message")
                        .value("Memory recall is currently unavailable"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(firstBody)
                .doesNotContain("sensitive")
                .doesNotContain("student_")
                .doesNotContain("req_999");

        String secondBody = mockMvc.perform(get("/api/v1/memory/briefing").session(session))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message")
                        .value("Memory recall is currently unavailable"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(secondBody)
                .doesNotContain("GENIFFY_API_KEY")
                .doesNotContain("student_");
    }

    @Test
    void unauthenticatedRecallReturns401() throws Exception {
        mockMvc.perform(get("/api/v1/memory/briefing"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Demo login required"));
    }

    @Test
    void confirmedLogicMisconceptionRoundTripRanksAssociatedQuestionFirst() throws Exception {
        MockHttpSession session = login("demo_student_1");
        long studentId = studentId("demo_student_1");
        long logicQuestionId = logicQuestionId();
        long unrelatedQuestionId = questionId("probability-two-dice-sum-seven");
        long attemptId = submitWrongAttempt(
                session,
                "roundtrip-logic-confirmed",
                logicQuestionId,
                "YES"
        );

        confirm(session, attemptId, "logic.quantifier_error")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.status").value("CONFIRMED"));

        ArgumentCaptor<String> spaceCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<GeniffyDtos.AddMemoryRequest> requestCaptor =
                ArgumentCaptor.forClass(GeniffyDtos.AddMemoryRequest.class);
        verify(geniffyClient, times(1)).addMemory(
                spaceCaptor.capture(),
                requestCaptor.capture()
        );
        assertThat(spaceCaptor.getValue()).isEqualTo("student_" + studentId);
        String savedMemoryText = requestCaptor.getValue().text();
        assertThat(savedMemoryText)
                .contains("logic.quantifier_error")
                .contains("logic-syllogism-quantifiers");

        when(geniffyClient.briefing(eq("student_" + studentId), any()))
                .thenReturn(new GeniffyDtos.BriefingResponse(
                        "Logic misconception briefing.",
                        List.of(new GeniffyDtos.GeniffyMemory(
                                101L,
                                savedMemoryText,
                                "detail",
                                "current"
                        )),
                        null
                ));

        String body = mockMvc.perform(get("/api/v1/questions/adaptive")
                        .param("limit", "8")
                        .session(session))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        List<Long> rankedIds = responseIds(body);
        assertThat(rankedIds)
                .hasSizeGreaterThan(1)
                .startsWith(logicQuestionId)
                .contains(unrelatedQuestionId);
        assertThat(rankedIds.indexOf(logicQuestionId))
                .isLessThan(rankedIds.indexOf(unrelatedQuestionId));
        assertThat(body)
                .doesNotContain(savedMemoryText)
                .doesNotContain("student_");
    }

    private MockHttpSession login(String username) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/demo-login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"%s"}
                                """.formatted(username)))
                .andExpect(status().isOk())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private long submitWrongAttempt(
            MockHttpSession session,
            String idempotencyKey
    ) throws Exception {
        return submitWrongAttempt(
                session,
                idempotencyKey,
                fractionsQuestionId(),
                "2/5"
        );
    }

    private long submitWrongAttempt(
            MockHttpSession session,
            String idempotencyKey,
            long questionId,
            String answer
    ) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/attempts")
                        .session(session)
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(submitPayload(questionId, answer)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.correct").value(false))
                .andReturn();
        return jsonLong(result.getResponse().getContentAsString(), "$.id");
    }

    private org.springframework.test.web.servlet.ResultActions confirm(
            MockHttpSession session,
            long attemptId,
            String confirmedMisconceptionKey
    ) throws Exception {
        return mockMvc.perform(post("/api/v1/attempts/{id}/confirm-analysis", attemptId)
                .session(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"confirmedMisconceptionKey":"%s"}
                        """.formatted(confirmedMisconceptionKey)));
    }

    private String submitPayload(long questionId, String answer) {
        return """
                {"questionId": %d, "answer": "%s", "reasoning": "private reasoning text",
                 "confidence": 4, "timeTakenSeconds": 42}
                """.formatted(questionId, answer);
    }

    private long fractionsQuestionId() {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM question WHERE external_key = 'fractions-denominator-addition'",
                Long.class
        );
    }

    private long logicQuestionId() {
        return questionId("logic-syllogism-quantifiers");
    }

    private long questionId(String externalKey) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM question WHERE external_key = ?",
                Long.class,
                externalKey
        );
    }

    private List<Long> responseIds(String body) {
        List<?> values = JsonPath.read(body, "$[*].id");
        return values.stream()
                .map(value -> ((Number) value).longValue())
                .toList();
    }

    private long studentId(String username) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM app_user WHERE username = ?",
                Long.class,
                username
        );
    }

    private long misconceptionId(long attemptId) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM student_misconception WHERE attempt_id = ?",
                Long.class,
                attemptId
        );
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

    private String syncErrorCode(long misconceptionId) {
        return jdbcTemplate.queryForObject(
                "SELECT last_error_code FROM geniffy_memory_sync WHERE misconception_id = ?",
                String.class,
                misconceptionId
        );
    }

    private long jsonLong(String body, String path) {
        Number value = JsonPath.read(body, path);
        return value.longValue();
    }
}
