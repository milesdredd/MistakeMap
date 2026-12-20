package com.mistakemap.syllabus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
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
import java.util.Arrays;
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
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "geniffy.sync.scheduler-enabled=false")
@AutoConfigureMockMvc
@Transactional
class SharedSyllabusContextIntegrationTest {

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
    private SharedSyllabusSpaceResolver sharedSpaceResolver;

    @Autowired
    private SharedSyllabusObjectiveCatalog objectiveCatalog;

    @MockitoBean
    private GeniffyClient geniffyClient;

    @BeforeEach
    void resetGeniffyClient() {
        reset(geniffyClient);
    }

    @Test
    void sharedSpaceIsFixedDistinctAndRequestCarriesNoStudentIdentity() throws Exception {
        MockHttpSession session = login("demo_student_1");
        long studentId = studentId("demo_student_1");
        String studentSpace = "student_" + studentId;
        String sharedSpace = sharedSpaceResolver.resolve();
        long geometryQuestionId = questionId("geometry-isosceles-angles");

        when(geniffyClient.briefing(eq(studentSpace), any()))
                .thenReturn(new GeniffyDtos.BriefingResponse("", List.of(), null));
        when(geniffyClient.briefing(eq(sharedSpace), any()))
                .thenReturn(new GeniffyDtos.BriefingResponse(
                        "Shared geometry objective.",
                        List.of(new GeniffyDtos.GeniffyMemory(
                                31L,
                                "Shared objective jee_advanced.geometry.triangles: Geometry Triangles.",
                                "detail",
                                "current"
                        )),
                        null
                ));

        String body = mockMvc.perform(get("/api/v1/questions/adaptive")
                        .param("limit", "1")
                        .param("space", studentSpace)
                        .param("studentId", Long.toString(studentId))
                        .session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(geometryQuestionId))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(sharedSpace)
                .isEqualTo(SharedSyllabusSpaceResolver.SHARED_SYLLABUS_SPACE)
                .isNotEqualTo(studentSpace)
                .doesNotContain("student_");
        assertThat(body)
                .doesNotContain("Shared geometry objective")
                .doesNotContain("jee_advanced.geometry.triangles")
                .doesNotContain(SharedSyllabusSpaceResolver.SHARED_SYLLABUS_SPACE)
                .doesNotContain("student_")
                .doesNotContain("demo_student_1");

        ArgumentCaptor<GeniffyDtos.BriefingRequest> sharedRequestCaptor =
                ArgumentCaptor.forClass(GeniffyDtos.BriefingRequest.class);
        verify(geniffyClient, times(1)).briefing(eq(studentSpace), any());
        verify(geniffyClient, times(1)).briefing(
                eq(sharedSpace),
                sharedRequestCaptor.capture()
        );
        GeniffyDtos.BriefingRequest sharedRequest = sharedRequestCaptor.getValue();
        assertThat(sharedRequest).isEqualTo(new GeniffyDtos.BriefingRequest(
                SharedSyllabusContextService.SHARED_BRIEFING_CUE,
                SharedSyllabusContextService.BRIEFING_PROJECT,
                SharedSyllabusContextService.BRIEFING_BUDGET_CHARS
        ));
        assertThat(sharedRequest.toString())
                .doesNotContain("demo_student_1")
                .doesNotContain("student_");
        verify(geniffyClient, never()).addMemory(anyString(), any());
        verify(geniffyClient, never()).forgetSpace(anyString());
    }

    @Test
    void sharedRecallFailureFallsBackToOrdinaryOrderWithoutLeakingDetails() throws Exception {
        MockHttpSession session = login("demo_student_1");
        String studentSpace = "student_" + studentId("demo_student_1");
        String sharedSpace = sharedSpaceResolver.resolve();
        List<Long> ordinaryIds = ordinaryQuestionIds(2);

        when(geniffyClient.briefing(eq(studentSpace), any()))
                .thenReturn(new GeniffyDtos.BriefingResponse("", List.of(), null));
        doThrow(new GeniffyException(
                503,
                "req-shared-secret",
                "sensitive shared detail for " + studentSpace,
                null
        )).doThrow(new IllegalStateException("GENIFFY_API_KEY is not configured"))
                .when(geniffyClient)
                .briefing(eq(sharedSpace), any());

        for (int attempt = 0; attempt < 2; attempt++) {
            String body = mockMvc.perform(get("/api/v1/questions/adaptive")
                            .param("limit", "2")
                            .session(session))
                    .andExpect(status().isOk())
                    .andReturn()
                    .getResponse()
                    .getContentAsString();

            assertThat(responseIds(body)).containsExactlyElementsOf(ordinaryIds);
            assertThat(body)
                    .doesNotContain("sensitive shared detail")
                    .doesNotContain("req-shared-secret")
                    .doesNotContain("GENIFFY_API_KEY")
                    .doesNotContain("student_")
                    .doesNotContain(SharedSyllabusSpaceResolver.SHARED_SYLLABUS_SPACE);
        }
        verify(geniffyClient, times(2)).briefing(eq(sharedSpace), any());
    }

    @Test
    void malformedEmptyAndUnmatchableSharedResponsesPreserveOrdinaryOrder() throws Exception {
        MockHttpSession session = login("demo_student_1");
        String studentSpace = "student_" + studentId("demo_student_1");
        String sharedSpace = sharedSpaceResolver.resolve();
        List<Long> ordinaryIds = ordinaryQuestionIds(2);

        when(geniffyClient.briefing(eq(studentSpace), any()))
                .thenReturn(new GeniffyDtos.BriefingResponse("", List.of(), null));
        when(geniffyClient.briefing(eq(sharedSpace), any()))
                .thenReturn(new GeniffyDtos.BriefingResponse(
                        "Shared malformed response.",
                        Arrays.asList(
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
                .thenReturn(null)
                .thenReturn(new GeniffyDtos.BriefingResponse(
                        "Shared unmatchable response.",
                        List.of(new GeniffyDtos.GeniffyMemory(
                                3L,
                                "Student enjoys solving music puzzles.",
                                "detail",
                                "current"
                        )),
                        null
                ));

        for (int attempt = 0; attempt < 3; attempt++) {
            String body = mockMvc.perform(get("/api/v1/questions/adaptive")
                            .param("limit", "2")
                            .session(session))
                    .andExpect(status().isOk())
                    .andReturn()
                    .getResponse()
                    .getContentAsString();

            assertThat(responseIds(body)).containsExactlyElementsOf(ordinaryIds);
            assertThat(body)
                    .doesNotContain("Shared malformed response")
                    .doesNotContain("Shared unmatchable response")
                    .doesNotContain("shared_syllabus")
                    .doesNotContain("student_");
        }
        verify(geniffyClient, times(3)).briefing(eq(sharedSpace), any());
    }

    @Test
    void personalConfirmedMisconceptionRankingRemainsAuthoritativeOverSharedContext()
            throws Exception {
        MockHttpSession session = login("demo_student_1");
        String studentSpace = "student_" + studentId("demo_student_1");
        String sharedSpace = sharedSpaceResolver.resolve();
        long probabilityQuestionId = questionId("probability-two-dice-sum-seven");
        long geometryQuestionId = questionId("geometry-isosceles-angles");

        long attemptId = submitAttempt(
                session,
                "shared-personal-precedence",
                probabilityQuestionId,
                "1/3"
        );
        confirm(session, attemptId, "probability.missing_case")
                .andExpect(status().isOk());

        when(geniffyClient.briefing(eq(studentSpace), any()))
                .thenReturn(new GeniffyDtos.BriefingResponse(
                        "Personal probability briefing.",
                        List.of(new GeniffyDtos.GeniffyMemory(
                                41L,
                                "Confirmed misconception probability.missing_case.",
                                "detail",
                                "current"
                        )),
                        null
                ));
        when(geniffyClient.briefing(eq(sharedSpace), any()))
                .thenReturn(new GeniffyDtos.BriefingResponse(
                        "Shared geometry briefing.",
                        List.of(new GeniffyDtos.GeniffyMemory(
                                42L,
                                "Shared objective jee_advanced.geometry.triangles: Geometry Triangles.",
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

        assertThat(responseIds(body))
                .containsExactly(probabilityQuestionId, geometryQuestionId);
        assertThat(body)
                .doesNotContain("Personal probability briefing")
                .doesNotContain("Shared geometry briefing")
                .doesNotContain("probability.missing_case")
                .doesNotContain("student_");
        verify(geniffyClient, times(1)).briefing(eq(studentSpace), any());
        verify(geniffyClient, times(1)).briefing(eq(sharedSpace), any());
    }

    @Test
    void sharedRecallFailureStillPreservesPersonalConfirmedRanking() throws Exception {
        MockHttpSession session = login("demo_student_1");
        String studentSpace = "student_" + studentId("demo_student_1");
        String sharedSpace = sharedSpaceResolver.resolve();
        long probabilityQuestionId = questionId("probability-two-dice-sum-seven");

        long attemptId = submitAttempt(
                session,
                "shared-failure-personal-ranking",
                probabilityQuestionId,
                "1/3"
        );
        confirm(session, attemptId, "probability.missing_case")
                .andExpect(status().isOk());

        when(geniffyClient.briefing(eq(studentSpace), any()))
                .thenReturn(new GeniffyDtos.BriefingResponse(
                        "Personal probability briefing.",
                        List.of(new GeniffyDtos.GeniffyMemory(
                                51L,
                                "Confirmed misconception probability.missing_case.",
                                "detail",
                                "current"
                        )),
                        null
                ));
        doThrow(new GeniffyException(
                503,
                "req-shared-down",
                "sensitive shared failure",
                null
        )).when(geniffyClient).briefing(eq(sharedSpace), any());

        String body = mockMvc.perform(get("/api/v1/questions/adaptive")
                        .param("limit", "1")
                        .session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(probabilityQuestionId))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(body)
                .doesNotContain("sensitive shared failure")
                .doesNotContain("student_");
        verify(geniffyClient, times(1)).briefing(eq(sharedSpace), any());
    }

    @Test
    void seededSyllabusObjectivesAreSmallDeterministicAndPublic() {
        List<SharedSyllabusObjective> first = objectiveCatalog.loadObjectives();
        List<SharedSyllabusObjective> second = objectiveCatalog.loadObjectives();

        assertThat(first).isEqualTo(second);
        assertThat(first)
                .extracting(SharedSyllabusObjective::key)
                .containsExactly(
                        "isi_bstat.combinatorics.counting",
                        "isi_bstat.logic.quantifiers",
                        "isi_bstat.probability.sample_spaces",
                        "jee_advanced.algebra.logic_and_implications",
                        "jee_advanced.arithmetic.fractions",
                        "jee_advanced.combinatorics.inclusion_exclusion",
                        "jee_advanced.geometry.triangles"
                );
        SharedSyllabusObjective fractions = first.stream()
                .filter(objective -> objective.key().equals(
                        "jee_advanced.arithmetic.fractions"
                ))
                .findFirst()
                .orElseThrow();
        assertThat(fractions.misconceptionKeys())
                .containsExactly(
                        "arithmetic.common_denominator_error",
                        "arithmetic.denominator_addition"
                );
        assertThat(first)
                .allSatisfy(objective -> {
                    assertThat(objective.exam()).isNotBlank();
                    assertThat(objective.topic()).isNotBlank();
                    assertThat(objective.subtopic()).isNotBlank();
                    assertThat(objective.misconceptionKeys()).isNotEmpty();
                });
    }

    @Test
    void sharedObjectivesExcludeRestrictedTeacherAndAiQuestions() {
        Long teacherId = jdbcTemplate.queryForObject(
                "SELECT id FROM app_user WHERE username = 'demo_teacher'",
                Long.class
        );
        Long courseId = jdbcTemplate.queryForObject("""
                INSERT INTO course (name, exam, created_by, created_at)
                VALUES ('Private Course', 'SECRET_EXAM', ?, CURRENT_TIMESTAMP)
                RETURNING id
                """, Long.class, teacherId);
        jdbcTemplate.update("""
                INSERT INTO question (
                    external_key, exam, topic, subtopic, difficulty, prompt,
                    answer_type, correct_answer, explanation,
                    primary_misconception_key, active, visibility, created_by,
                    course_id, generated_by_ai
                ) VALUES
                    ('teacher-hidden-objective', 'SECRET_EXAM', 'Secret Topic',
                     'Secret Subtopic', 'EASY', 'Hidden teacher prompt', 'EXACT',
                     'hidden', 'Hidden explanation', 'general.unclassified_error',
                     TRUE, 'RESTRICTED', ?, ?, FALSE),
                    ('ai-hidden-objective', 'SECRET_EXAM', 'Secret Topic',
                     'Secret Subtopic', 'EASY', 'Hidden AI prompt', 'EXACT',
                     'hidden', 'Hidden explanation', 'general.unclassified_error',
                     TRUE, 'RESTRICTED', ?, ?, TRUE)
                """, teacherId, courseId, teacherId, courseId);

        List<SharedSyllabusObjective> objectives = objectiveCatalog.loadObjectives();

        assertThat(objectives).hasSize(7);
        assertThat(objectives)
                .extracting(SharedSyllabusObjective::exam)
                .doesNotContain("SECRET_EXAM");
        assertThat(objectives)
                .extracting(SharedSyllabusObjective::topic)
                .doesNotContain("Secret Topic");
    }

    private List<Long> ordinaryQuestionIds(int limit) {
        return jdbcTemplate.queryForList(
                "SELECT id FROM question WHERE active = true ORDER BY id ASC LIMIT ?",
                Long.class,
                limit
        );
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

    private long submitAttempt(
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
