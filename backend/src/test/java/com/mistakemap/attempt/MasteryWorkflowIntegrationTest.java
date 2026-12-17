package com.mistakemap.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.mistakemap.geniffy.GeniffyClient;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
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
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "geniffy.sync.scheduler-enabled=false")
@AutoConfigureMockMvc
class MasteryWorkflowIntegrationTest {

    private static final String DENOMINATOR_ADDITION =
            "arithmetic.denominator_addition";
    private static final String COMMON_DENOMINATOR_ERROR =
            "arithmetic.common_denominator_error";
    private static final String MISSING_PROBABILITY_CASE =
            "probability.missing_case";
    private static final String FRACTIONS_QUESTION =
            "fractions-denominator-addition";
    private static final String TARGETED_FRACTIONS_QUESTION =
            "fractions-targeted-common-denominator";
    private static final String PROBABILITY_QUESTION =
            "probability-two-dice-sum-seven";
    private static final String ALGEBRA_QUESTION =
            "algebra-implication-square";
    private static final AtomicInteger USER_SEQUENCE = new AtomicInteger();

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
    void firstQualifyingAttemptIsInProgressAndSecondDistinctAttemptMasters()
            throws Exception {
        TestStudent student = loginNewStudent();
        long wrongAttemptId = submitWrongAttempt(
                student.session(),
                "m1-wrong",
                questionId(FRACTIONS_QUESTION),
                "2/5"
        );

        confirm(student.session(), wrongAttemptId, DENOMINATOR_ADDITION)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.masteryStatus").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.analysis.qualifyingAttemptCount").value(0))
                .andExpect(jsonPath("$.analysis.masteredAt").value(nullValue()));

        submitCorrectAttempt(
                student.session(),
                "m1-correct-1",
                questionId(FRACTIONS_QUESTION),
                "5/6"
        );

        mockMvc.perform(get("/api/v1/attempts/{id}", wrongAttemptId)
                        .session(student.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.analysis.masteryStatus").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.analysis.qualifyingAttemptCount").value(1))
                .andExpect(jsonPath("$.analysis.masteredAt").value(nullValue()));
        assertThat(masteredEventCount(student.id(), DENOMINATOR_ADDITION)).isZero();

        long secondCorrectAttemptId = submitCorrectAttempt(
                student.session(),
                "m1-correct-2",
                questionId(TARGETED_FRACTIONS_QUESTION),
                "5/12"
        );

        String body = mockMvc.perform(get("/api/v1/attempts/{id}", wrongAttemptId)
                        .session(student.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.masteryStatus").value("MASTERED"))
                .andExpect(jsonPath("$.analysis.qualifyingAttemptCount").value(2))
                .andExpect(jsonPath("$.analysis.masteredAt").isNotEmpty())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(body)
                .doesNotContain("student_" + student.id())
                .doesNotContain(student.username());

        assertThat(masteredEventCount(student.id(), DENOMINATOR_ADDITION)).isEqualTo(1);
        assertThat(masteredEventCount(student.id())).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                """
                SELECT attempt_id
                FROM mastery_event
                WHERE student_id = ?
                  AND misconception_key = ?
                  AND event_type = 'MASTERED'
                """,
                Long.class,
                student.id(),
                DENOMINATOR_ADDITION
        )).isEqualTo(secondCorrectAttemptId);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM mastery_event WHERE attempt_id = ? AND event_type = 'CONFIRMED'",
                Long.class,
                wrongAttemptId
        )).isEqualTo(1);
    }

    @Test
    void replayedIdempotentCorrectAttemptDoesNotCountTwice() throws Exception {
        TestStudent student = loginNewStudent();
        long wrongAttemptId = submitWrongAttempt(
                student.session(),
                "m2-wrong",
                questionId(FRACTIONS_QUESTION),
                "2/5"
        );
        confirm(student.session(), wrongAttemptId, DENOMINATOR_ADDITION)
                .andExpect(status().isOk());

        long fractionsQuestionId = questionId(FRACTIONS_QUESTION);
        long firstAttemptId = submitCorrectAttempt(
                student.session(),
                "m2-correct-replay",
                fractionsQuestionId,
                "5/6"
        );

        mockMvc.perform(post("/api/v1/attempts")
                        .session(student.session())
                        .header("Idempotency-Key", "m2-correct-replay")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(attemptPayload(fractionsQuestionId, "5/6")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(firstAttemptId));

        mockMvc.perform(get("/api/v1/attempts/{id}", wrongAttemptId)
                        .session(student.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.masteryStatus").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.analysis.qualifyingAttemptCount").value(1));
        assertThat(jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM attempt
                WHERE student_id = ?
                  AND idempotency_key = 'm2-correct-replay'
                """,
                Long.class,
                student.id()
        )).isEqualTo(1);
        assertThat(masteredEventCount(student.id(), DENOMINATOR_ADDITION)).isZero();

        long secondAttemptId = submitCorrectAttempt(
                student.session(),
                "m2-correct-2",
                questionId(TARGETED_FRACTIONS_QUESTION),
                "5/12"
        );

        mockMvc.perform(post("/api/v1/attempts")
                        .session(student.session())
                        .header("Idempotency-Key", "m2-correct-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(attemptPayload(
                                questionId(TARGETED_FRACTIONS_QUESTION),
                                "5/12"
                        )))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(secondAttemptId));

        mockMvc.perform(get("/api/v1/attempts/{id}", wrongAttemptId)
                        .session(student.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.masteryStatus").value("MASTERED"))
                .andExpect(jsonPath("$.analysis.qualifyingAttemptCount").value(2));
        assertThat(masteredEventCount(student.id(), DENOMINATOR_ADDITION)).isEqualTo(1);
    }

    @Test
    void incorrectAndUnrelatedAttemptsDoNotAdvanceMastery() throws Exception {
        TestStudent student = loginNewStudent();
        long wrongAttemptId = submitWrongAttempt(
                student.session(),
                "m3-wrong",
                questionId(FRACTIONS_QUESTION),
                "2/5"
        );
        confirm(student.session(), wrongAttemptId, DENOMINATOR_ADDITION)
                .andExpect(status().isOk());

        submitWrongAttempt(
                student.session(),
                "m3-wrong-after-confirm",
                questionId(FRACTIONS_QUESTION),
                "3/6"
        );
        submitCorrectAttempt(
                student.session(),
                "m3-unrelated-correct",
                questionId(ALGEBRA_QUESTION),
                "FALSE"
        );

        mockMvc.perform(get("/api/v1/attempts/{id}", wrongAttemptId)
                        .session(student.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.masteryStatus").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.analysis.qualifyingAttemptCount").value(0))
                .andExpect(jsonPath("$.analysis.masteredAt").value(nullValue()));
        assertThat(masteredEventCount(student.id(), DENOMINATOR_ADDITION)).isZero();
    }

    @Test
    void attemptSubmittedBeforeConfirmationDoesNotCount() throws Exception {
        TestStudent student = loginNewStudent();
        submitCorrectAttempt(
                student.session(),
                "m4-before-confirmation",
                questionId(FRACTIONS_QUESTION),
                "5/6"
        );
        long wrongAttemptId = submitWrongAttempt(
                student.session(),
                "m4-wrong",
                questionId(FRACTIONS_QUESTION),
                "2/5"
        );
        confirm(student.session(), wrongAttemptId, DENOMINATOR_ADDITION)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.masteryStatus").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.analysis.qualifyingAttemptCount").value(0));

        submitCorrectAttempt(
                student.session(),
                "m4-after-one",
                questionId(TARGETED_FRACTIONS_QUESTION),
                "5/12"
        );
        mockMvc.perform(get("/api/v1/attempts/{id}", wrongAttemptId)
                        .session(student.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.masteryStatus").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.analysis.qualifyingAttemptCount").value(1));

        submitCorrectAttempt(
                student.session(),
                "m4-after-two",
                questionId(FRACTIONS_QUESTION),
                "5/6"
        );
        mockMvc.perform(get("/api/v1/attempts/{id}", wrongAttemptId)
                        .session(student.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.masteryStatus").value("MASTERED"))
                .andExpect(jsonPath("$.analysis.qualifyingAttemptCount").value(2));
        assertThat(masteredEventCount(student.id(), DENOMINATOR_ADDITION)).isEqualTo(1);
    }

    @Test
    void masteryProgressIsIsolatedPerStudent() throws Exception {
        TestStudent firstStudent = loginNewStudent();
        TestStudent secondStudent = loginNewStudent();

        long firstWrongAttemptId = submitWrongAttempt(
                firstStudent.session(),
                "m5-first-wrong",
                questionId(FRACTIONS_QUESTION),
                "2/5"
        );
        confirm(firstStudent.session(), firstWrongAttemptId, DENOMINATOR_ADDITION)
                .andExpect(status().isOk());
        long secondWrongAttemptId = submitWrongAttempt(
                secondStudent.session(),
                "m5-second-wrong",
                questionId(FRACTIONS_QUESTION),
                "2/5"
        );
        confirm(secondStudent.session(), secondWrongAttemptId, DENOMINATOR_ADDITION)
                .andExpect(status().isOk());

        submitCorrectAttempt(
                firstStudent.session(),
                "m5-first-correct-1",
                questionId(FRACTIONS_QUESTION),
                "5/6"
        );
        submitCorrectAttempt(
                firstStudent.session(),
                "m5-first-correct-2",
                questionId(TARGETED_FRACTIONS_QUESTION),
                "5/12"
        );
        submitCorrectAttempt(
                secondStudent.session(),
                "m5-second-correct-1",
                questionId(FRACTIONS_QUESTION),
                "5/6"
        );

        mockMvc.perform(get("/api/v1/attempts/{id}", firstWrongAttemptId)
                        .session(firstStudent.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.masteryStatus").value("MASTERED"))
                .andExpect(jsonPath("$.analysis.qualifyingAttemptCount").value(2));
        mockMvc.perform(get("/api/v1/attempts/{id}", secondWrongAttemptId)
                        .session(secondStudent.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.masteryStatus").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.analysis.qualifyingAttemptCount").value(1))
                .andExpect(jsonPath("$.analysis.masteredAt").value(nullValue()));

        assertThat(masteredEventCount(firstStudent.id(), DENOMINATOR_ADDITION))
                .isEqualTo(1);
        assertThat(masteredEventCount(secondStudent.id(), DENOMINATOR_ADDITION))
                .isZero();
    }

    @Test
    void separateMisconceptionsAreEvaluatedIndependently() throws Exception {
        TestStudent student = loginNewStudent();
        long fractionsWrongAttemptId = submitWrongAttempt(
                student.session(),
                "m6-fractions-wrong",
                questionId(FRACTIONS_QUESTION),
                "2/5"
        );
        confirm(student.session(), fractionsWrongAttemptId, DENOMINATOR_ADDITION)
                .andExpect(status().isOk());
        long probabilityWrongAttemptId = submitWrongAttempt(
                student.session(),
                "m6-probability-wrong",
                questionId(PROBABILITY_QUESTION),
                "1/3"
        );
        confirm(student.session(), probabilityWrongAttemptId, MISSING_PROBABILITY_CASE)
                .andExpect(status().isOk());

        submitCorrectAttempt(
                student.session(),
                "m6-probability-correct-1",
                questionId(PROBABILITY_QUESTION),
                "1/6"
        );
        submitCorrectAttempt(
                student.session(),
                "m6-probability-correct-2",
                questionId(PROBABILITY_QUESTION),
                "1/6"
        );

        mockMvc.perform(get("/api/v1/attempts/{id}", probabilityWrongAttemptId)
                        .session(student.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.masteryStatus").value("MASTERED"))
                .andExpect(jsonPath("$.analysis.qualifyingAttemptCount").value(2));
        mockMvc.perform(get("/api/v1/attempts/{id}", fractionsWrongAttemptId)
                        .session(student.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.masteryStatus").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.analysis.qualifyingAttemptCount").value(0));

        assertThat(masteredEventCount(student.id(), MISSING_PROBABILITY_CASE))
                .isEqualTo(1);
        assertThat(masteredEventCount(student.id(), DENOMINATOR_ADDITION)).isZero();
    }

    @Test
    void oneAttemptCanBeQualifyingEvidenceForTwoConfirmedMisconceptions()
            throws Exception {
        TestStudent student = loginNewStudent();
        long firstWrongAttemptId = submitWrongAttempt(
                student.session(),
                "m7-wrong-1",
                questionId(FRACTIONS_QUESTION),
                "2/5"
        );
        confirm(student.session(), firstWrongAttemptId, DENOMINATOR_ADDITION)
                .andExpect(status().isOk());
        long secondWrongAttemptId = submitWrongAttempt(
                student.session(),
                "m7-wrong-2",
                questionId(FRACTIONS_QUESTION),
                "2/5"
        );
        confirm(student.session(), secondWrongAttemptId, COMMON_DENOMINATOR_ERROR)
                .andExpect(status().isOk());

        submitCorrectAttempt(
                student.session(),
                "m7-correct-1",
                questionId(FRACTIONS_QUESTION),
                "5/6"
        );
        long secondCorrectAttemptId = submitCorrectAttempt(
                student.session(),
                "m7-correct-2",
                questionId(TARGETED_FRACTIONS_QUESTION),
                "5/12"
        );

        assertThat(masteredEventCount(student.id(), DENOMINATOR_ADDITION)).isEqualTo(1);
        assertThat(masteredEventCount(student.id(), COMMON_DENOMINATOR_ERROR)).isEqualTo(1);
        List<Long> masteredAttemptIds = jdbcTemplate.queryForList(
                """
                SELECT attempt_id
                FROM mastery_event
                WHERE student_id = ?
                  AND event_type = 'MASTERED'
                ORDER BY misconception_key ASC
                """,
                Long.class,
                student.id()
        );
        assertThat(masteredAttemptIds)
                .containsExactly(secondCorrectAttemptId, secondCorrectAttemptId);
    }

    @Test
    void duplicateConfirmationDoesNotResetProgressOrDuplicateTransitions()
            throws Exception {
        TestStudent student = loginNewStudent();
        long wrongAttemptId = submitWrongAttempt(
                student.session(),
                "m8-wrong",
                questionId(FRACTIONS_QUESTION),
                "2/5"
        );
        confirm(student.session(), wrongAttemptId, DENOMINATOR_ADDITION)
                .andExpect(status().isOk());
        submitCorrectAttempt(
                student.session(),
                "m8-correct-1",
                questionId(FRACTIONS_QUESTION),
                "5/6"
        );

        confirm(student.session(), wrongAttemptId, DENOMINATOR_ADDITION)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.masteryStatus").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.analysis.qualifyingAttemptCount").value(1));
        confirm(student.session(), wrongAttemptId, DENOMINATOR_ADDITION)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.masteryStatus").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.analysis.qualifyingAttemptCount").value(1));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM mastery_event WHERE attempt_id = ? AND event_type = 'CONFIRMED'",
                Long.class,
                wrongAttemptId
        )).isEqualTo(1);

        long secondCorrectAttemptId = submitCorrectAttempt(
                student.session(),
                "m8-correct-2",
                questionId(TARGETED_FRACTIONS_QUESTION),
                "5/12"
        );
        confirm(student.session(), wrongAttemptId, DENOMINATOR_ADDITION)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.masteryStatus").value("MASTERED"))
                .andExpect(jsonPath("$.analysis.qualifyingAttemptCount").value(2))
                .andExpect(jsonPath("$.analysis.masteredAt").isNotEmpty());
        assertThat(masteredEventCount(student.id(), DENOMINATOR_ADDITION)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                """
                SELECT attempt_id
                FROM mastery_event
                WHERE student_id = ?
                  AND misconception_key = ?
                  AND event_type = 'MASTERED'
                """,
                Long.class,
                student.id(),
                DENOMINATOR_ADDITION
        )).isEqualTo(secondCorrectAttemptId);

        submitCorrectAttempt(
                student.session(),
                "m8-correct-3",
                questionId(FRACTIONS_QUESTION),
                "5/6"
        );
        mockMvc.perform(get("/api/v1/attempts/{id}", wrongAttemptId)
                        .session(student.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.masteryStatus").value("MASTERED"))
                .andExpect(jsonPath("$.analysis.qualifyingAttemptCount").value(3));
        assertThat(masteredEventCount(student.id(), DENOMINATOR_ADDITION)).isEqualTo(1);
    }

    @Test
    void concurrentDistinctCorrectAttemptsCreateSingleMasteryTransition() throws Exception {
        TestStudent student = loginNewStudent();
        long wrongAttemptId = submitWrongAttempt(
                student.session(),
                "m9-wrong",
                questionId(FRACTIONS_QUESTION),
                "2/5"
        );
        confirm(student.session(), wrongAttemptId, DENOMINATOR_ADDITION)
                .andExpect(status().isOk());

        MockHttpSession firstSession = login(student.username());
        MockHttpSession secondSession = login(student.username());
        long firstQuestionId = questionId(FRACTIONS_QUESTION);
        long secondQuestionId = questionId(TARGETED_FRACTIONS_QUESTION);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<MvcResult> first = executor.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return mockMvc.perform(post("/api/v1/attempts")
                                .session(firstSession)
                                .header("Idempotency-Key", "m9-correct-a")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(attemptPayload(firstQuestionId, "5/6")))
                        .andReturn();
            });
            Future<MvcResult> second = executor.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return mockMvc.perform(post("/api/v1/attempts")
                                .session(secondSession)
                                .header("Idempotency-Key", "m9-correct-b")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(attemptPayload(secondQuestionId, "5/12")))
                        .andReturn();
            });
            start.countDown();
            MvcResult firstResult = first.get(30, TimeUnit.SECONDS);
            MvcResult secondResult = second.get(30, TimeUnit.SECONDS);
            assertThat(firstResult.getResponse().getStatus()).isEqualTo(201);
            assertThat(secondResult.getResponse().getStatus()).isEqualTo(201);
            long firstAttemptId = responseId(firstResult);
            long secondAttemptId = responseId(secondResult);
            assertThat(firstAttemptId).isNotEqualTo(secondAttemptId);

            mockMvc.perform(get("/api/v1/attempts/{id}", wrongAttemptId)
                            .session(student.session()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.analysis.masteryStatus").value("MASTERED"))
                    .andExpect(jsonPath("$.analysis.qualifyingAttemptCount").value(2));
            assertThat(masteredEventCount(student.id(), DENOMINATOR_ADDITION))
                    .isEqualTo(1);
            Long eventAttemptId = jdbcTemplate.queryForObject(
                    """
                    SELECT attempt_id
                    FROM mastery_event
                    WHERE student_id = ?
                      AND misconception_key = ?
                      AND event_type = 'MASTERED'
                    """,
                    Long.class,
                    student.id(),
                    DENOMINATOR_ADDITION
            );
            assertThat(eventAttemptId).isIn(firstAttemptId, secondAttemptId);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void concurrentReplayOfSameIdempotencyKeyDoesNotDuplicateEvidence() throws Exception {
        TestStudent student = loginNewStudent();
        long wrongAttemptId = submitWrongAttempt(
                student.session(),
                "m10-wrong",
                questionId(FRACTIONS_QUESTION),
                "2/5"
        );
        confirm(student.session(), wrongAttemptId, DENOMINATOR_ADDITION)
                .andExpect(status().isOk());

        MockHttpSession firstSession = login(student.username());
        MockHttpSession secondSession = login(student.username());
        long fractionsQuestionId = questionId(FRACTIONS_QUESTION);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<MvcResult> first = executor.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return mockMvc.perform(
                        post("/api/v1/attempts")
                                .session(firstSession)
                                .header("Idempotency-Key", "m10-same-key")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(attemptPayload(fractionsQuestionId, "5/6")))
                        .andReturn();
            });
            Future<MvcResult> second = executor.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return mockMvc.perform(
                        post("/api/v1/attempts")
                                .session(secondSession)
                                .header("Idempotency-Key", "m10-same-key")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(attemptPayload(fractionsQuestionId, "5/6")))
                        .andReturn();
            });
            start.countDown();
            MvcResult firstResult = first.get(30, TimeUnit.SECONDS);
            MvcResult secondResult = second.get(30, TimeUnit.SECONDS);
            assertThat(List.of(
                    firstResult.getResponse().getStatus(),
                    secondResult.getResponse().getStatus()
            )).containsExactlyInAnyOrder(200, 201);
            assertThat(responseId(firstResult)).isEqualTo(responseId(secondResult));
        } finally {
            executor.shutdownNow();
        }

        assertThat(jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM attempt
                WHERE student_id = ?
                  AND idempotency_key = 'm10-same-key'
                """,
                Long.class,
                student.id()
        )).isEqualTo(1);
        mockMvc.perform(get("/api/v1/attempts/{id}", wrongAttemptId)
                        .session(student.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.masteryStatus").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.analysis.qualifyingAttemptCount").value(1));
        assertThat(masteredEventCount(student.id(), DENOMINATOR_ADDITION)).isZero();

        submitCorrectAttempt(
                student.session(),
                "m10-second-distinct",
                questionId(TARGETED_FRACTIONS_QUESTION),
                "5/12"
        );
        mockMvc.perform(get("/api/v1/attempts/{id}", wrongAttemptId)
                        .session(student.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.masteryStatus").value("MASTERED"))
                .andExpect(jsonPath("$.analysis.qualifyingAttemptCount").value(2));
        assertThat(masteredEventCount(student.id(), DENOMINATOR_ADDITION)).isEqualTo(1);
    }

    private TestStudent loginNewStudent() throws Exception {
        int sequence = USER_SEQUENCE.incrementAndGet();
        String username = "mastery_test_" + sequence;
        jdbcTemplate.update(
                """
                INSERT INTO app_user (username, display_name, created_at)
                VALUES (?, 'Mastery Test Student', NOW())
                """,
                username
        );
        long studentId = jdbcTemplate.queryForObject(
                "SELECT id FROM app_user WHERE username = ?",
                Long.class,
                username
        );
        return new TestStudent(studentId, username, login(username));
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
            long questionId,
            String answer
    ) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/attempts")
                        .session(session)
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(attemptPayload(questionId, answer)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.correct").value(false))
                .andReturn();
        return responseId(result);
    }

    private long submitCorrectAttempt(
            MockHttpSession session,
            String idempotencyKey,
            long questionId,
            String answer
    ) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/attempts")
                        .session(session)
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(attemptPayload(questionId, answer)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.correct").value(true))
                .andReturn();
        return responseId(result);
    }

    private ResultActions confirm(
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

    private String attemptPayload(long questionId, String answer) {
        return """
                {"questionId": %d, "answer": "%s",
                 "reasoning": "private mastery reasoning text",
                 "confidence": 4, "timeTakenSeconds": 12}
                """.formatted(questionId, answer);
    }

    private long questionId(String externalKey) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM question WHERE external_key = ?",
                Long.class,
                externalKey
        );
    }

    private long responseId(MvcResult result) throws Exception {
        Number value = JsonPath.read(
                result.getResponse().getContentAsString(),
                "$.id"
        );
        return value.longValue();
    }

    private long masteredEventCount(long studentId) {
        return jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM mastery_event
                WHERE student_id = ?
                  AND event_type = 'MASTERED'
                """,
                Long.class,
                studentId
        );
    }

    private long masteredEventCount(long studentId, String misconceptionKey) {
        return jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM mastery_event
                WHERE student_id = ?
                  AND misconception_key = ?
                  AND event_type = 'MASTERED'
                """,
                Long.class,
                studentId,
                misconceptionKey
        );
    }

    private record TestStudent(
            long id,
            String username,
            MockHttpSession session
    ) {
    }
}
