package com.mistakemap.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.mistakemap.geniffy.GeniffyClient;
import com.mistakemap.geniffy.GeniffyDtos;
import com.mistakemap.geniffy.GeniffyException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "geniffy.sync.scheduler-enabled=false")
@AutoConfigureMockMvc
@Transactional
class AdaptiveQuestionWorkflowIntegrationTest {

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
    void unauthenticatedAdaptiveRequestReturns401() throws Exception {
        mockMvc.perform(get("/api/v1/questions/adaptive"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Demo login required"));
    }

    @Test
    void matchingConfirmedMisconceptionPrioritizesRelevantQuestionWithoutLeakingData()
            throws Exception {
        MockHttpSession session = login("demo_student_1");
        long studentId = studentId("demo_student_1");
        long probabilityQuestionId = questionId("probability-two-dice-sum-seven");

        long attemptId = submitAttempt(session, "adaptive-probability", probabilityQuestionId, "1/3");
        confirm(session, attemptId, "probability.missing_case")
                .andExpect(status().isOk());

        when(geniffyClient.briefing(eq("student_" + studentId), any()))
                .thenReturn(new GeniffyDtos.BriefingResponse(
                        "Internal briefing for probability.",
                        List.of(new GeniffyDtos.GeniffyMemory(
                                99L,
                                "Confirmed misconception probability.missing_case: "
                                        + "Missing sample-space case.",
                                "detail",
                                "current"
                        )),
                        5
                ));

        mockMvc.perform(get("/api/v1/questions/adaptive")
                        .param("limit", "1")
                        .session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(probabilityQuestionId))
                .andExpect(jsonPath("$[0].prompt").isNotEmpty())
                .andExpect(jsonPath("$[0].correctAnswer").doesNotExist())
                .andExpect(jsonPath("$[0].explanation").doesNotExist())
                .andExpect(jsonPath("$[0].primaryMisconceptionKey").doesNotExist())
                .andExpect(jsonPath("$[0].briefing").doesNotExist())
                .andExpect(jsonPath("$[0].memories").doesNotExist())
                .andExpect(jsonPath("$[0].space").doesNotExist())
                .andExpect(jsonPath("$[0].studentId").doesNotExist());

        verify(geniffyClient, times(1)).briefing(eq("student_" + studentId), any());
    }

    @Test
    void studentsWithDifferentMemoriesReceiveDifferentRankingsAndSpaces() throws Exception {
        MockHttpSession firstStudent = login("demo_student_1");
        MockHttpSession secondStudent = login("demo_student_2");
        long firstStudentId = studentId("demo_student_1");
        long secondStudentId = studentId("demo_student_2");
        long fractionsQuestionId = questionId("fractions-denominator-addition");
        long combinatoricsQuestionId = questionId("combinatorics-committee-of-three");

        long firstAttemptId = submitAttempt(
                firstStudent,
                "adaptive-first-student",
                fractionsQuestionId,
                "2/5"
        );
        confirm(firstStudent, firstAttemptId, "arithmetic.denominator_addition")
                .andExpect(status().isOk());

        long secondAttemptId = submitAttempt(
                secondStudent,
                "adaptive-second-student",
                combinatoricsQuestionId,
                "20"
        );
        confirm(secondStudent, secondAttemptId, "combinatorics.permutation_vs_combination")
                .andExpect(status().isOk());

        when(geniffyClient.briefing(eq("student_" + firstStudentId), any()))
                .thenReturn(new GeniffyDtos.BriefingResponse(
                        "first briefing",
                        List.of(new GeniffyDtos.GeniffyMemory(
                                1L,
                                "Confirmed misconception arithmetic.denominator_addition.",
                                "detail",
                                "current"
                        )),
                        null
                ));
        when(geniffyClient.briefing(eq("student_" + secondStudentId), any()))
                .thenReturn(new GeniffyDtos.BriefingResponse(
                        "second briefing",
                        List.of(new GeniffyDtos.GeniffyMemory(
                                2L,
                                "Confirmed misconception "
                                        + "combinatorics.permutation_vs_combination.",
                                "detail",
                                "current"
                        )),
                        null
                ));

        String firstBody = mockMvc.perform(get("/api/v1/questions/adaptive")
                        .param("limit", "1")
                        .param("space", "student_" + secondStudentId)
                        .param("studentId", Long.toString(secondStudentId))
                        .session(firstStudent))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(responseIds(firstBody)).containsExactly(fractionsQuestionId);
        assertThat(firstBody)
                .doesNotContain("student_")
                .doesNotContain("demo_student_1")
                .doesNotContain("Confirmed misconception");

        String secondBody = mockMvc.perform(get("/api/v1/questions/adaptive")
                        .param("limit", "1")
                        .session(secondStudent))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(responseIds(secondBody)).containsExactly(combinatoricsQuestionId);

        verify(geniffyClient, times(1)).briefing(eq("student_" + firstStudentId), any());
        verify(geniffyClient, times(1)).briefing(eq("student_" + secondStudentId), any());
    }

    @Test
    void emptyMemoryFallsBackToOrdinaryQuestionOrder() throws Exception {
        MockHttpSession session = login("demo_student_1");
        long studentId = studentId("demo_student_1");
        long attemptId = submitAttempt(
                session,
                "adaptive-empty-memory",
                questionId("probability-two-dice-sum-seven"),
                "1/3"
        );
        confirm(session, attemptId, "probability.missing_case")
                .andExpect(status().isOk());

        when(geniffyClient.briefing(eq("student_" + studentId), any()))
                .thenReturn(new GeniffyDtos.BriefingResponse("", List.of(), null));

        String body = mockMvc.perform(get("/api/v1/questions/adaptive")
                        .param("limit", "2")
                        .session(session))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        List<Long> ordinaryIds = jdbcTemplate.queryForList(
                "SELECT id FROM question WHERE active = true ORDER BY id ASC LIMIT 2",
                Long.class
        );
        assertThat(responseIds(body)).containsExactlyElementsOf(ordinaryIds);
    }

    @Test
    void malformedOrNullRecallFallsBackToOrdinaryOrderWithoutLeakingMemory() throws Exception {
        MockHttpSession session = login("demo_student_1");
        long studentId = studentId("demo_student_1");
        long attemptId = submitAttempt(
                session,
                "adaptive-malformed-memory",
                questionId("fractions-denominator-addition"),
                "2/5"
        );
        confirm(session, attemptId, "arithmetic.denominator_addition")
                .andExpect(status().isOk());

        when(geniffyClient.briefing(eq("student_" + studentId), any()))
                .thenReturn(new GeniffyDtos.BriefingResponse(
                        "malformed briefing",
                        java.util.Arrays.asList(
                                null,
                                new GeniffyDtos.GeniffyMemory(
                                        1L,
                                        null,
                                        "detail",
                                        "current"
                                ),
                                new GeniffyDtos.GeniffyMemory(
                                        2L,
                                        "   ",
                                        "detail",
                                        "current"
                                )
                        ),
                        null
                ))
                .thenReturn(null);

        List<Long> ordinaryIds = jdbcTemplate.queryForList(
                "SELECT id FROM question WHERE active = true ORDER BY id ASC LIMIT 2",
                Long.class
        );

        String firstBody = mockMvc.perform(get("/api/v1/questions/adaptive")
                        .param("limit", "2")
                        .session(session))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(responseIds(firstBody)).containsExactlyElementsOf(ordinaryIds);
        assertThat(firstBody)
                .doesNotContain("malformed briefing")
                .doesNotContain("student_");

        String secondBody = mockMvc.perform(get("/api/v1/questions/adaptive")
                        .param("limit", "2")
                        .session(session))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(responseIds(secondBody)).containsExactlyElementsOf(ordinaryIds);
        assertThat(secondBody).doesNotContain("student_");

        verify(geniffyClient, times(2)).briefing(eq("student_" + studentId), any());
    }

    @Test
    void geniffyFailureAndMissingConfigurationFallBackWithoutLeakingDetails() throws Exception {
        MockHttpSession session = login("demo_student_1");
        long studentId = studentId("demo_student_1");
        long attemptId = submitAttempt(
                session,
                "adaptive-geniffy-failure",
                questionId("fractions-denominator-addition"),
                "2/5"
        );
        confirm(session, attemptId, "arithmetic.denominator_addition")
                .andExpect(status().isOk());

        doThrow(new GeniffyException(
                503,
                "req-secret",
                "sensitive detail for student_" + studentId,
                null
        )).doThrow(new IllegalStateException("GENIFFY_API_KEY is not configured"))
                .when(geniffyClient)
                .briefing(anyString(), any());

        String firstBody = mockMvc.perform(get("/api/v1/questions/adaptive")
                        .param("limit", "2")
                        .session(session))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(responseIds(firstBody)).hasSize(2);
        assertThat(firstBody)
                .doesNotContain("sensitive")
                .doesNotContain("student_")
                .doesNotContain("req-secret");

        String secondBody = mockMvc.perform(get("/api/v1/questions/adaptive")
                        .param("limit", "2")
                        .session(session))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(responseIds(secondBody)).hasSize(2);
        assertThat(secondBody)
                .doesNotContain("GENIFFY_API_KEY")
                .doesNotContain("student_");

        verify(geniffyClient, times(2)).briefing(eq("student_" + studentId), any());
    }

    @Test
    void unmatchableFreeTextMemoryFallsBackSafely() throws Exception {
        MockHttpSession session = login("demo_student_1");
        long studentId = studentId("demo_student_1");
        long attemptId = submitAttempt(
                session,
                "adaptive-unmatchable-memory",
                questionId("fractions-denominator-addition"),
                "2/5"
        );
        confirm(session, attemptId, "arithmetic.denominator_addition")
                .andExpect(status().isOk());

        when(geniffyClient.briefing(eq("student_" + studentId), any()))
                .thenReturn(new GeniffyDtos.BriefingResponse(
                        "Unrelated briefing.",
                        List.of(new GeniffyDtos.GeniffyMemory(
                                77L,
                                "Student enjoys solving music puzzles.",
                                "detail",
                                "current"
                        )),
                        null
                ));

        String body = mockMvc.perform(get("/api/v1/questions/adaptive")
                        .param("limit", "2")
                        .session(session))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        List<Long> ordinaryIds = jdbcTemplate.queryForList(
                "SELECT id FROM question WHERE active = true ORDER BY id ASC LIMIT 2",
                Long.class
        );
        assertThat(responseIds(body)).containsExactlyElementsOf(ordinaryIds);
    }

    @Test
    void unconfirmedProposalDoesNotInfluenceSelectionEvenIfMemoryMentionsIt() throws Exception {
        MockHttpSession session = login("demo_student_1");
        long studentId = studentId("demo_student_1");
        long probabilityQuestionId = questionId("probability-two-dice-sum-seven");
        long firstQuestionId = jdbcTemplate.queryForObject(
                "SELECT id FROM question WHERE active = true ORDER BY id ASC LIMIT 1",
                Long.class
        );

        submitAttempt(session, "adaptive-unconfirmed", probabilityQuestionId, "1/3");

        when(geniffyClient.briefing(eq("student_" + studentId), any()))
                .thenReturn(new GeniffyDtos.BriefingResponse(
                        "briefing",
                        List.of(new GeniffyDtos.GeniffyMemory(
                                5L,
                                "Confirmed misconception probability.missing_case.",
                                "detail",
                                "current"
                        )),
                        null
                ));

        String body = mockMvc.perform(get("/api/v1/questions/adaptive")
                        .param("limit", "1")
                        .session(session))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(responseIds(body)).containsExactly(firstQuestionId);
    }

    @Test
    void examTopicFiltersAndLimitsAreRespected() throws Exception {
        MockHttpSession session = login("demo_student_1");
        long studentId = studentId("demo_student_1");

        when(geniffyClient.briefing(eq("student_" + studentId), any()))
                .thenReturn(new GeniffyDtos.BriefingResponse("", List.of(), null));

        String topicBody = mockMvc.perform(get("/api/v1/questions/adaptive")
                        .param("topic", "Geometry")
                        .param("limit", "10")
                        .session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].topic").value("Geometry"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(responseIds(topicBody))
                .containsExactly(questionId("geometry-isosceles-angles"));

        String examBody = mockMvc.perform(get("/api/v1/questions/adaptive")
                        .param("exam", "isi_bstat")
                        .param("limit", "10")
                        .session(session))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<?> exams = JsonPath.read(examBody, "$[*].exam");
        assertThat(exams).hasSize(3).allMatch("ISI_BSTAT"::equals);
        List<Long> examIds = responseIds(examBody);
        assertThat(examIds).hasSize(3).doesNotHaveDuplicates();

        mockMvc.perform(get("/api/v1/questions/adaptive")
                        .param("limit", "1")
                        .session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        mockMvc.perform(get("/api/v1/questions/adaptive")
                        .param("limit", "0")
                        .session(session))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/questions/adaptive")
                        .param("limit", "51")
                        .session(session))
                .andExpect(status().isBadRequest());
    }

    @Test
    void correctlyAnsweredQuestionsAreExcludedFromAdaptiveSelection() throws Exception {
        MockHttpSession session = login("demo_student_1");
        long studentId = studentId("demo_student_1");
        long fractionsQuestionId = questionId("fractions-denominator-addition");

        submitAttempt(session, "adaptive-correct-fractions", fractionsQuestionId, "5/6");

        when(geniffyClient.briefing(eq("student_" + studentId), any()))
                .thenReturn(new GeniffyDtos.BriefingResponse("", List.of(), null));

        String body = mockMvc.perform(get("/api/v1/questions/adaptive")
                        .param("limit", "10")
                        .session(session))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        List<Long> ids = responseIds(body);
        assertThat(ids)
                .hasSize(7)
                .doesNotContain(fractionsQuestionId)
                .doesNotHaveDuplicates();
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

    private Long submitAttempt(
            MockHttpSession session,
            String idempotencyKey,
            long questionId,
            String answer
    ) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/attempts")
                        .session(session)
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "questionId": %d,
                                  "answer": "%s",
                                  "reasoning": "private reasoning text",
                                  "confidence": 4,
                                  "timeTakenSeconds": 42
                                }
                                """.formatted(questionId, answer)))
                .andExpect(status().isCreated())
                .andReturn();
        return jsonLong(result.getResponse().getContentAsString(), "$.id");
    }

    private long questionId(String externalKey) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM question WHERE external_key = ?",
                Long.class,
                externalKey
        );
    }

    private long studentId(String username) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM app_user WHERE username = ?",
                Long.class,
                username
        );
    }

    private long jsonLong(String body, String path) {
        Number value = JsonPath.read(body, path);
        return value.longValue();
    }

    private List<Long> responseIds(String body) {
        List<?> values = JsonPath.read(body, "$[*].id");
        return values.stream()
                .map(value -> ((Number) value).longValue())
                .toList();
    }
}
