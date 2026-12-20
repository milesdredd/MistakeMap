package com.mistakemap.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.OffsetDateTime;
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
class TeacherAnalyticsWorkflowIntegrationTest {

    private static final String DENOMINATOR_ADDITION =
            "arithmetic.denominator_addition";
    private static final String COMMON_DENOMINATOR_ERROR =
            "arithmetic.common_denominator_error";
    private static final String MISSING_PROBABILITY_CASE =
            "probability.missing_case";
    private static final String ANGLE_SUM_ERROR =
            "geometry.angle_sum_error";
    private static final String PERMUTATION_VS_COMBINATION =
            "combinatorics.permutation_vs_combination";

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
    void teacherAnalyticsRequiresTeacherSessionAndPreservesRoleIsolation()
            throws Exception {
        mockMvc.perform(get("/api/v1/teacher/analytics/misconceptions"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Demo login required"));

        MvcResult studentLogin = mockMvc.perform(post("/api/v1/auth/demo-login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"demo_student_1","role":"TEACHER","studentId":999}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("STUDENT"))
                .andReturn();
        MockHttpSession studentSession =
                (MockHttpSession) studentLogin.getRequest().getSession(false);
        mockMvc.perform(get("/api/v1/auth/me").session(studentSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("demo_student_1"))
                .andExpect(jsonPath("$.role").value("STUDENT"));

        mockMvc.perform(get("/api/v1/teacher/analytics/misconceptions")
                        .session(studentSession))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Teacher access required"));

        MockHttpSession teacherSession = login("demo_teacher");
        mockMvc.perform(get("/api/v1/auth/me").session(teacherSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("demo_teacher"))
                .andExpect(jsonPath("$.displayName").value("Demo Teacher"))
                .andExpect(jsonPath("$.role").value("TEACHER"));

        mockMvc.perform(get("/api/v1/questions").session(teacherSession))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Student access required"));

        mockMvc.perform(get("/api/v1/teacher/analytics/misconceptions")
                        .session(teacherSession))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/auth/demo-logout").session(teacherSession))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/teacher/analytics/misconceptions")
                        .session(teacherSession))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void emptyDatasetReturnsZeroSummaryAndEmptyMisconceptions() throws Exception {
        MockHttpSession teacherSession = login("demo_teacher");

        mockMvc.perform(get("/api/v1/teacher/analytics/misconceptions")
                        .session(teacherSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.totalAffectedStudents").value(0))
                .andExpect(jsonPath("$.summary.totalConfirmedRecords").value(0))
                .andExpect(jsonPath("$.summary.mostFrequentMisconceptions.length()").value(0))
                .andExpect(jsonPath("$.misconceptions.length()").value(0));
    }

    @Test
    void analyticsAreIsolatedToTheRequestingTeachersOwnedCourses() throws Exception {
        seedAnalyticsData();
        jdbcTemplate.update("""
                INSERT INTO app_user (username, display_name, role, created_at)
                VALUES ('other_teacher', 'Other Teacher', 'TEACHER', CURRENT_TIMESTAMP)
                """);
        long otherCourseId = insertCourse(
                "other_teacher",
                "Other Teacher Course",
                "JEE_ADVANCED"
        );
        long otherStudentId = insertStudent("other_student", "Other Student");
        jdbcTemplate.update(
                "UPDATE app_user SET course_id = ? WHERE id = ?",
                otherCourseId,
                otherStudentId
        );
        insertConfirmedMisconception(
                otherStudentId,
                questionId("geometry-isosceles-angles"),
                ANGLE_SUM_ERROR,
                ANGLE_SUM_ERROR,
                "other-teacher-confirmed"
        );

        MockHttpSession otherTeacher = login("other_teacher");
        mockMvc.perform(get("/api/v1/teacher/analytics/misconceptions")
                        .session(otherTeacher))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.totalAffectedStudents").value(1))
                .andExpect(jsonPath("$.summary.totalConfirmedRecords").value(1))
                .andExpect(jsonPath("$.misconceptions.length()").value(1))
                .andExpect(jsonPath("$.misconceptions[0].misconceptionKey")
                        .value(ANGLE_SUM_ERROR));

        MockHttpSession demoTeacher = login("demo_teacher");
        mockMvc.perform(get("/api/v1/teacher/analytics/misconceptions")
                        .session(demoTeacher))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.totalAffectedStudents").value(3))
                .andExpect(jsonPath("$.summary.totalConfirmedRecords").value(6))
                .andExpect(jsonPath("$.misconceptions.length()").value(3));
    }

    @Test
    void aggregatesConfirmedMisconceptionsByDistinctStudentsAndExcludesProposed()
            throws Exception {
        seedAnalyticsData();
        MockHttpSession teacherSession = login("demo_teacher");

        MvcResult result = mockMvc.perform(get("/api/v1/teacher/analytics/misconceptions")
                        .session(teacherSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.totalAffectedStudents").value(3))
                .andExpect(jsonPath("$.summary.totalConfirmedRecords").value(6))
                .andExpect(jsonPath("$.summary.mostFrequentMisconceptions.length()").value(3))
                .andExpect(jsonPath("$.summary.mostFrequentMisconceptions[0].misconceptionKey")
                        .value(DENOMINATOR_ADDITION))
                .andExpect(jsonPath("$.misconceptions.length()").value(3))
                .andExpect(jsonPath("$.misconceptions[0].misconceptionKey")
                        .value(DENOMINATOR_ADDITION))
                .andExpect(jsonPath("$.misconceptions[0].label")
                        .value("Denominator addition"))
                .andExpect(jsonPath("$.misconceptions[0].topic").value("Arithmetic"))
                .andExpect(jsonPath("$.misconceptions[0].exam").value("JEE_ADVANCED"))
                .andExpect(jsonPath("$.misconceptions[0].affectedStudentCount").value(2))
                .andExpect(jsonPath("$.misconceptions[0].confirmedRecordCount").value(3))
                .andExpect(jsonPath("$.misconceptions[0].studentId").doesNotExist())
                .andExpect(jsonPath("$.misconceptions[0].username").doesNotExist())
                .andExpect(jsonPath("$.misconceptions[0].reasoning").doesNotExist())
                .andExpect(jsonPath("$.misconceptions[1].misconceptionKey")
                        .value(MISSING_PROBABILITY_CASE))
                .andExpect(jsonPath("$.misconceptions[1].label")
                        .value("Missing sample-space case"))
                .andExpect(jsonPath("$.misconceptions[1].topic").value("Probability"))
                .andExpect(jsonPath("$.misconceptions[1].exam").value("ISI_BSTAT"))
                .andExpect(jsonPath("$.misconceptions[1].affectedStudentCount").value(2))
                .andExpect(jsonPath("$.misconceptions[1].confirmedRecordCount").value(2))
                .andExpect(jsonPath("$.misconceptions[2].misconceptionKey")
                        .value(ANGLE_SUM_ERROR))
                .andExpect(jsonPath("$.misconceptions[2].topic").value("Geometry"))
                .andExpect(jsonPath("$.misconceptions[2].exam").value("JEE_ADVANCED"))
                .andExpect(jsonPath("$.misconceptions[2].affectedStudentCount").value(1))
                .andExpect(jsonPath("$.misconceptions[2].confirmedRecordCount").value(1))
                .andReturn();

        String body = result.getResponse().getContentAsString();
        assertThat(body)
                .doesNotContain("analytics_student_1")
                .doesNotContain("analytics_student_2")
                .doesNotContain("analytics_student_3")
                .doesNotContain("Demo Student")
                .doesNotContain("private reasoning")
                .doesNotContain("submittedAnswer")
                .doesNotContain("studentId")
                .doesNotContain("username")
                .doesNotContain("reasoning")
                .doesNotContain("confirmedAt")
                .doesNotContain(COMMON_DENOMINATOR_ERROR)
                .doesNotContain(PERMUTATION_VS_COMBINATION);

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM student_misconception WHERE confirmation_state = 'PROPOSED'",
                Long.class
        )).isEqualTo(2);
    }

    @Test
    void filtersByTopicAndExamCaseInsensitivelyAndSupportsEmptyMatches()
            throws Exception {
        seedAnalyticsData();
        MockHttpSession teacherSession = login("demo_teacher");

        mockMvc.perform(get("/api/v1/teacher/analytics/misconceptions")
                        .param("topic", "  arithmetic  ")
                        .param("exam", "jee_advanced")
                        .session(teacherSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.totalAffectedStudents").value(2))
                .andExpect(jsonPath("$.summary.totalConfirmedRecords").value(3))
                .andExpect(jsonPath("$.summary.mostFrequentMisconceptions.length()").value(1))
                .andExpect(jsonPath("$.misconceptions.length()").value(1))
                .andExpect(jsonPath("$.misconceptions[0].misconceptionKey")
                        .value(DENOMINATOR_ADDITION));

        mockMvc.perform(get("/api/v1/teacher/analytics/misconceptions")
                        .param("exam", "isi_bstat")
                        .session(teacherSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.totalAffectedStudents").value(2))
                .andExpect(jsonPath("$.summary.totalConfirmedRecords").value(2))
                .andExpect(jsonPath("$.misconceptions.length()").value(1))
                .andExpect(jsonPath("$.misconceptions[0].misconceptionKey")
                        .value(MISSING_PROBABILITY_CASE));

        mockMvc.perform(get("/api/v1/teacher/analytics/misconceptions")
                        .param("topic", "Arithmetic")
                        .param("exam", "ISI_BSTAT")
                        .session(teacherSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.totalAffectedStudents").value(0))
                .andExpect(jsonPath("$.summary.totalConfirmedRecords").value(0))
                .andExpect(jsonPath("$.summary.mostFrequentMisconceptions.length()").value(0))
                .andExpect(jsonPath("$.misconceptions.length()").value(0));
    }

    private void seedAnalyticsData() {
        long studentOneId = insertStudent("analytics_student_1", "Analytics Student One");
        long studentTwoId = insertStudent("analytics_student_2", "Analytics Student Two");
        long studentThreeId = insertStudent("analytics_student_3", "Analytics Student Three");
        assignToOwnedCourse(studentOneId, studentTwoId, studentThreeId);

        long fractionsQuestionId = questionId("fractions-denominator-addition");
        long targetedFractionsQuestionId =
                questionId("fractions-targeted-common-denominator");
        long probabilityQuestionId = questionId("probability-two-dice-sum-seven");
        long geometryQuestionId = questionId("geometry-isosceles-angles");

        insertConfirmedMisconception(
                studentOneId,
                fractionsQuestionId,
                DENOMINATOR_ADDITION,
                DENOMINATOR_ADDITION,
                "analytics-confirmed-1"
        );
        insertConfirmedMisconception(
                studentOneId,
                targetedFractionsQuestionId,
                DENOMINATOR_ADDITION,
                DENOMINATOR_ADDITION,
                "analytics-confirmed-2"
        );
        insertConfirmedMisconception(
                studentTwoId,
                fractionsQuestionId,
                DENOMINATOR_ADDITION,
                DENOMINATOR_ADDITION,
                "analytics-confirmed-3"
        );
        insertConfirmedMisconception(
                studentTwoId,
                probabilityQuestionId,
                MISSING_PROBABILITY_CASE,
                MISSING_PROBABILITY_CASE,
                "analytics-confirmed-4"
        );
        insertConfirmedMisconception(
                studentThreeId,
                probabilityQuestionId,
                MISSING_PROBABILITY_CASE,
                MISSING_PROBABILITY_CASE,
                "analytics-confirmed-5"
        );
        insertConfirmedMisconception(
                studentThreeId,
                geometryQuestionId,
                ANGLE_SUM_ERROR,
                ANGLE_SUM_ERROR,
                "analytics-confirmed-6"
        );

        insertProposedMisconception(
                studentThreeId,
                targetedFractionsQuestionId,
                DENOMINATOR_ADDITION,
                "analytics-proposed-1"
        );
        insertProposedMisconception(
                studentOneId,
                fractionsQuestionId,
                PERMUTATION_VS_COMBINATION,
                "analytics-proposed-2"
        );
    }

    private long insertStudent(String username, String displayName) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO app_user (username, display_name, role, created_at)
                VALUES (?, ?, 'STUDENT', CURRENT_TIMESTAMP)
                RETURNING id
                """, Long.class, username, displayName);
    }

    private long insertCourse(String teacherUsername, String name, String exam) {
        Long teacherId = jdbcTemplate.queryForObject(
                "SELECT id FROM app_user WHERE username = ?",
                Long.class,
                teacherUsername
        );
        return jdbcTemplate.queryForObject("""
                INSERT INTO course (name, exam, created_by, created_at)
                VALUES (?, ?, ?, CURRENT_TIMESTAMP)
                RETURNING id
                """, Long.class, name, exam, teacherId);
    }

    private void assignToOwnedCourse(long... studentIds) {
        long courseId = insertCourse("demo_teacher", "Analytics Course", "JEE_ADVANCED");
        for (long studentId : studentIds) {
            jdbcTemplate.update(
                    "UPDATE app_user SET course_id = ? WHERE id = ?",
                    courseId,
                    studentId
            );
        }
    }

    private long questionId(String externalKey) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM question WHERE external_key = ?",
                Long.class,
                externalKey
        );
    }

    private void insertConfirmedMisconception(
            long studentId,
            long questionId,
            String proposedKey,
            String confirmedKey,
            String idempotencyKey
    ) {
        long attemptId = insertAttempt(
                studentId,
                questionId,
                false,
                idempotencyKey
        );
        OffsetDateTime now = OffsetDateTime.now();
        jdbcTemplate.update("""
                INSERT INTO student_misconception (
                    attempt_id, proposed_misconception_key,
                    confirmed_misconception_key, confirmation_state,
                    proposed_at, confirmed_at
                ) VALUES (?, ?, ?, 'CONFIRMED', ?, ?)
                """, attemptId, proposedKey, confirmedKey, now, now);
    }

    private void insertProposedMisconception(
            long studentId,
            long questionId,
            String proposedKey,
            String idempotencyKey
    ) {
        long attemptId = insertAttempt(
                studentId,
                questionId,
                false,
                idempotencyKey
        );
        jdbcTemplate.update("""
                INSERT INTO student_misconception (
                    attempt_id, proposed_misconception_key,
                    confirmed_misconception_key, confirmation_state,
                    proposed_at, confirmed_at
                ) VALUES (?, ?, NULL, 'PROPOSED', ?, NULL)
                """, attemptId, proposedKey, OffsetDateTime.now());
    }

    private long insertAttempt(
            long studentId,
            long questionId,
            boolean correct,
            String idempotencyKey
    ) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO attempt (
                    student_id, question_id, submitted_answer, reasoning,
                    confidence, time_taken_seconds, correct, submitted_at,
                    idempotency_key
                ) VALUES (?, ?, 'private answer', 'private reasoning', 3, 12, ?,
                          CURRENT_TIMESTAMP, ?)
                RETURNING id
                """, Long.class, studentId, questionId, correct, idempotencyKey);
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
}
