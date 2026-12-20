package com.mistakemap.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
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
class StudentAttemptWorkflowIntegrationTest {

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

    @Test
    void unauthenticatedStudentRequestsReturn401() throws Exception {
        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/questions"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/attempts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(submitPayload(fractionsQuestionId(), "5/6")))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/attempts/1"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/attempts/1/confirm-analysis")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"confirmedMisconceptionKey":"arithmetic.denominator_addition"}
                                """))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/auth/demo-login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"not-a-seeded-student"}
                                """))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void demoLoginCreatesSessionAndQuestionListingHidesAnswers() throws Exception {
        MockHttpSession session = login("demo_student_1");

        mockMvc.perform(get("/api/v1/auth/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("demo_student_1"))
                .andExpect(jsonPath("$.displayName").value("Demo Student One"));
        mockMvc.perform(get("/api/v1/auth/me").session(session))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/questions").param("limit", "2").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").isNumber())
                .andExpect(jsonPath("$[0].prompt").isNotEmpty())
                .andExpect(jsonPath("$[0].exam").isNotEmpty())
                .andExpect(jsonPath("$[0].topic").isNotEmpty())
                .andExpect(jsonPath("$[0].answerType").value("EXACT"))
                .andExpect(jsonPath("$[0].correctAnswer").doesNotExist())
                .andExpect(jsonPath("$[0].explanation").doesNotExist())
                .andExpect(jsonPath("$[0].primaryMisconceptionKey").doesNotExist());

        mockMvc.perform(get("/api/v1/questions")
                        .param("exam", "jee_advanced")
                        .param("topic", "arithmetic")
                        .param("limit", "10")
                        .session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].topic").value("Arithmetic"));

        mockMvc.perform(get("/api/v1/questions").param("limit", "0").session(session))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/questions").param("limit", "51").session(session))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/auth/demo-logout").session(session))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/auth/me").session(session))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void correctAttemptIsGradedAndHasNoMisconceptionProposal() throws Exception {
        MockHttpSession session = login("demo_student_1");

        mockMvc.perform(post("/api/v1/attempts")
                        .session(session)
                        .header("Idempotency-Key", "correct-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(submitPayload(fractionsQuestionId(), " 5 / 6 ")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.correct").value(true))
                .andExpect(jsonPath("$.submittedAnswer").value("5 / 6"))
                .andExpect(jsonPath("$.confidence").value(4))
                .andExpect(jsonPath("$.timeTakenSeconds").value(42))
                .andExpect(jsonPath("$.submittedAt").isNotEmpty())
                .andExpect(jsonPath("$.analysis").value(nullValue()));

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM student_misconception",
                Long.class
        )).isZero();
    }

    @Test
    void wrongAttemptProposesMisconceptionAndStudentCanAcceptAndCorrectIt() throws Exception {
        MockHttpSession session = login("demo_student_1");

        MvcResult submission = mockMvc.perform(post("/api/v1/attempts")
                        .session(session)
                        .header("Idempotency-Key", "wrong-confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(submitPayload(fractionsQuestionId(), "2/5")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.correct").value(false))
                .andExpect(jsonPath("$.analysis.status").value("PROPOSED"))
                .andExpect(jsonPath("$.analysis.proposed.key")
                        .value("arithmetic.denominator_addition"))
                .andExpect(jsonPath("$.analysis.confirmed").value(nullValue()))
                .andExpect(jsonPath("$.analysis.corrected").value(false))
                .andExpect(jsonPath("$.analysis.confirmedAt").value(nullValue()))
                .andReturn();

        long attemptId = jsonLong(submission.getResponse().getContentAsString(), "$.id");

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM mastery_event WHERE attempt_id = ?",
                Long.class,
                attemptId
        )).isZero();

        mockMvc.perform(post("/api/v1/attempts/{id}/confirm-analysis", attemptId)
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"confirmedMisconceptionKey":"arithmetic.denominator_addition"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.analysis.proposed.key")
                        .value("arithmetic.denominator_addition"))
                .andExpect(jsonPath("$.analysis.confirmed.key")
                        .value("arithmetic.denominator_addition"))
                .andExpect(jsonPath("$.analysis.corrected").value(false))
                .andExpect(jsonPath("$.analysis.confirmedAt").isNotEmpty());

        mockMvc.perform(post("/api/v1/attempts/{id}/confirm-analysis", attemptId)
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"confirmedMisconceptionKey":"arithmetic.common_denominator_error"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.analysis.confirmed.key")
                        .value("arithmetic.common_denominator_error"))
                .andExpect(jsonPath("$.analysis.corrected").value(true));

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM mastery_event WHERE attempt_id = ? AND event_type = 'CONFIRMED'",
                Long.class,
                attemptId
        )).isEqualTo(1);

        assertThat(jdbcTemplate.queryForObject(
                "SELECT misconception_key FROM mastery_event WHERE attempt_id = ? AND event_type = 'CONFIRMED'",
                String.class,
                attemptId
        )).isEqualTo("arithmetic.common_denominator_error");
    }

    @Test
    void studentCanCorrectProposedMisconception() throws Exception {
        MockHttpSession session = login("demo_student_1");
        long attemptId = submitWrongAttempt(session, "wrong-correct", "2/5");

        mockMvc.perform(post("/api/v1/attempts/{id}/confirm-analysis", attemptId)
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"confirmedMisconceptionKey":"arithmetic.common_denominator_error"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.analysis.proposed.key")
                        .value("arithmetic.denominator_addition"))
                .andExpect(jsonPath("$.analysis.confirmed.key")
                        .value("arithmetic.common_denominator_error"))
                .andExpect(jsonPath("$.analysis.corrected").value(true));

        assertThat(jdbcTemplate.queryForObject(
                "SELECT misconception_key FROM mastery_event WHERE attempt_id = ?",
                String.class,
                attemptId
        )).isEqualTo("arithmetic.common_denominator_error");
    }

    @Test
    void duplicateIdempotencyKeyReturnsOriginalAttemptAndRejectsDifferentPayload() throws Exception {
        MockHttpSession session = login("demo_student_1");

        MvcResult first = mockMvc.perform(post("/api/v1/attempts")
                        .session(session)
                        .header("Idempotency-Key", "idem-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(submitPayload(fractionsQuestionId(), "2/5")))
                .andExpect(status().isCreated())
                .andReturn();
        long attemptId = jsonLong(first.getResponse().getContentAsString(), "$.id");

        mockMvc.perform(post("/api/v1/attempts")
                        .session(session)
                        .header("Idempotency-Key", "idem-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(submitPayload(fractionsQuestionId(), "2/5")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(attemptId));

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM attempt WHERE idempotency_key = 'idem-1'",
                Long.class
        )).isEqualTo(1);

        mockMvc.perform(post("/api/v1/attempts")
                        .session(session)
                        .header("Idempotency-Key", "idem-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(submitPayload(fractionsQuestionId(), "5/6")))
                .andExpect(status().isConflict());

        MockHttpSession secondStudent = login("demo_student_2");
        mockMvc.perform(post("/api/v1/attempts")
                        .session(secondStudent)
                        .header("Idempotency-Key", "idem-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(submitPayload(fractionsQuestionId(), "2/5")))
                .andExpect(status().isCreated());
    }

    @Test
    void studentCannotRetrieveOrConfirmAnotherStudentsAttempt() throws Exception {
        MockHttpSession firstStudent = login("demo_student_1");
        long attemptId = submitWrongAttempt(firstStudent, "owner-check", "2/5");

        mockMvc.perform(get("/api/v1/attempts/{id}", attemptId).session(firstStudent))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(attemptId))
                .andExpect(jsonPath("$.analysis.proposed.key")
                        .value("arithmetic.denominator_addition"));

        MockHttpSession secondStudent = login("demo_student_2");
        mockMvc.perform(get("/api/v1/attempts/{id}", attemptId).session(secondStudent))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/attempts/{id}/confirm-analysis", attemptId)
                        .session(secondStudent)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"confirmedMisconceptionKey":"arithmetic.denominator_addition"}
                                """))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/attempts/{id}", 999_999L).session(firstStudent))
                .andExpect(status().isNotFound());
    }

    @Test
    void attemptUsesSessionStudentAndIgnoresClientSuppliedStudentId() throws Exception {
        MockHttpSession session = login("demo_student_2");
        long studentOneId = jdbcTemplate.queryForObject(
                "SELECT id FROM app_user WHERE username = 'demo_student_1'",
                Long.class
        );
        long studentTwoId = jdbcTemplate.queryForObject(
                "SELECT id FROM app_user WHERE username = 'demo_student_2'",
                Long.class
        );

        MvcResult result = mockMvc.perform(post("/api/v1/attempts")
                        .session(session)
                        .header("Idempotency-Key", "spoof-check")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"studentId": %d, "questionId": %d, "answer": "5/6",
                                 "reasoning": "Common denominator.", "confidence": 4,
                                 "timeTakenSeconds": 20}
                                """.formatted(studentOneId, fractionsQuestionId())))
                .andExpect(status().isCreated())
                .andReturn();
        long attemptId = jsonLong(result.getResponse().getContentAsString(), "$.id");

        assertThat(jdbcTemplate.queryForObject(
                "SELECT student_id FROM attempt WHERE id = ?",
                Long.class,
                attemptId
        )).isEqualTo(studentTwoId);
    }

    @Test
    void validationAndConflictErrorsReturnAppropriateStatuses() throws Exception {
        MockHttpSession session = login("demo_student_1");

        mockMvc.perform(post("/api/v1/attempts")
                        .session(session)
                        .header("Idempotency-Key", "invalid-input")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"questionId": %d, "answer": " ", "reasoning": "because",
                                 "confidence": 6, "timeTakenSeconds": -1}
                                """.formatted(fractionsQuestionId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.answer").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors.confidence").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors.timeTakenSeconds").isNotEmpty());

        mockMvc.perform(post("/api/v1/attempts")
                        .session(session)
                        .header("Idempotency-Key", "   ")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(submitPayload(fractionsQuestionId(), "5/6")))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/attempts")
                        .session(session)
                        .header("Idempotency-Key", "missing-question")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(submitPayload(999_999L, "5/6")))
                .andExpect(status().isNotFound());

        long correctAttemptId = submitCorrectAttempt(session, "correct-conflict");
        mockMvc.perform(post("/api/v1/attempts/{id}/confirm-analysis", correctAttemptId)
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"confirmedMisconceptionKey":"arithmetic.denominator_addition"}
                                """))
                .andExpect(status().isConflict());

        long wrongAttemptId = submitWrongAttempt(session, "unknown-key", "2/5");
        mockMvc.perform(post("/api/v1/attempts/{id}/confirm-analysis", wrongAttemptId)
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"confirmedMisconceptionKey":"not.a.real.misconception"}
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/attempts")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(submitPayload(fractionsQuestionId(), "5/6")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.idempotencyKey").isNotEmpty());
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
            String idempotencyKey,
            String answer
    ) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/attempts")
                        .session(session)
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(submitPayload(fractionsQuestionId(), answer)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.correct").value(false))
                .andReturn();
        return jsonLong(result.getResponse().getContentAsString(), "$.id");
    }

    private long submitCorrectAttempt(
            MockHttpSession session,
            String idempotencyKey
    ) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/attempts")
                        .session(session)
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(submitPayload(fractionsQuestionId(), "5/6")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.correct").value(true))
                .andReturn();
        return jsonLong(result.getResponse().getContentAsString(), "$.id");
    }

    private String submitPayload(long questionId, String answer) {
        return """
                {"questionId": %d, "answer": "%s", "reasoning": "I used the common denominator carefully.",
                 "confidence": 4, "timeTakenSeconds": 42}
                """.formatted(questionId, answer);
    }

    private long fractionsQuestionId() {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM question WHERE external_key = 'fractions-denominator-addition'",
                Long.class
        );
    }

    private long jsonLong(String body, String path) {
        Number value = JsonPath.read(body, path);
        return value.longValue();
    }
}
