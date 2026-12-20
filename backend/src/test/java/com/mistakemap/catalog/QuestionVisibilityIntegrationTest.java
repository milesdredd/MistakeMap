package com.mistakemap.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.mistakemap.ai.AiClient;
import java.util.List;
import java.util.UUID;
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
@SpringBootTest(properties = {
        "geniffy.sync.scheduler-enabled=false",
        "ai.api-key=test-key",
        "ai.model=test-model"
})
@AutoConfigureMockMvc
@Transactional
class QuestionVisibilityIntegrationTest {

    private static final String EXAM = "VISIBILITY_EXAM";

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
    private AiClient aiClient;

    @BeforeEach
    void resetAiClient() {
        reset(aiClient);
        when(aiClient.isConfigured()).thenReturn(true);
    }

    @Test
    void studentListingsAdaptiveAndAttemptsEnforceVisibilityAndQuarantineLegacyGlobal()
            throws Exception {
        MockHttpSession teacher = login("demo_teacher");
        MockHttpSession studentOne = login("demo_student_1");
        MockHttpSession studentTwo = login("demo_student_2");
        long courseOne = createCourse(teacher, "Course One", EXAM);
        long courseTwo = createCourse(teacher, "Course Two", EXAM);
        assignCourse(studentOne, courseOne);
        assignCourse(studentTwo, courseTwo);
        long courseOneQuestion = createCourseQuestion(teacher, courseOne, "Course one question");
        long courseTwoQuestion = createCourseQuestion(teacher, courseTwo, "Course two question");
        long legacyGlobalQuestion = insertLegacyGlobalQuestion(
                "demo_teacher",
                "Legacy global question"
        );
        long publicQuestion = jdbcTemplate.queryForObject(
                "SELECT id FROM question WHERE external_key = 'fractions-denominator-addition'",
                Long.class
        );

        assertThat(listedQuestionIds(studentOne, EXAM))
                .contains(courseOneQuestion)
                .doesNotContain(courseTwoQuestion, legacyGlobalQuestion);
        assertThat(listedQuestionIds(studentTwo, EXAM))
                .contains(courseTwoQuestion)
                .doesNotContain(courseOneQuestion, legacyGlobalQuestion);
        assertThat(listedQuestionIds(studentOne, "JEE_ADVANCED"))
                .contains(publicQuestion);
        assertThat(adaptiveQuestionIds(studentOne))
                .contains(courseOneQuestion)
                .doesNotContain(courseTwoQuestion, legacyGlobalQuestion);
        assertThat(adaptiveQuestionIds(studentTwo))
                .contains(courseTwoQuestion)
                .doesNotContain(courseOneQuestion, legacyGlobalQuestion);

        mockMvc.perform(post("/api/v1/attempts")
                        .session(studentOne)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(attemptPayload(legacyGlobalQuestion)))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/attempts")
                        .session(studentOne)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(attemptPayload(courseTwoQuestion)))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/attempts")
                        .session(studentOne)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(attemptPayload(courseOneQuestion)))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/teacher/questions").session(teacher))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + legacyGlobalQuestion + ")]")
                        .isNotEmpty());
        mockMvc.perform(put(
                        "/api/v1/teacher/questions/{questionId}/course",
                        legacyGlobalQuestion)
                        .session(teacher)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courseId": %d}
                                """.formatted(courseOne)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.courseId").value(courseOne))
                .andExpect(jsonPath("$.exam").value(EXAM))
                .andExpect(jsonPath("$.visibility").value("RESTRICTED"));

        assertThat(listedQuestionIds(studentOne, EXAM))
                .contains(courseOneQuestion, legacyGlobalQuestion);
        assertThat(adaptiveQuestionIds(studentOne))
                .contains(legacyGlobalQuestion)
                .doesNotContain(courseTwoQuestion, courseOneQuestion);
        assertThat(listedQuestionIds(studentTwo, EXAM))
                .doesNotContain(legacyGlobalQuestion);
        mockMvc.perform(post("/api/v1/attempts")
                        .session(studentOne)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(attemptPayload(legacyGlobalQuestion)))
                .andExpect(status().isCreated());
    }

    @Test
    void teacherCreationAndAssignmentEnforceCourseOwnershipAndValidation() throws Exception {
        MockHttpSession teacher = login("demo_teacher");
        insertTeacher("other_teacher", "Other Teacher");
        MockHttpSession otherTeacher = login("other_teacher");
        long teacherCourse = createCourse(teacher, "Teacher Course", EXAM);
        long otherCourse = createCourse(otherTeacher, "Other Course", EXAM);
        long ownedLegacy = insertLegacyGlobalQuestion("demo_teacher", "Owned legacy");
        long otherLegacy = insertLegacyGlobalQuestion("other_teacher", "Other legacy");

        mockMvc.perform(post("/api/v1/teacher/courses/{courseId}/questions", otherCourse)
                        .session(teacher)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(questionPayload("Wrong owner", true)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/teacher/courses/{courseId}/questions", teacherCourse)
                        .session(otherTeacher)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(questionPayload("Wrong owner", true)))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/teacher/questions/{questionId}/course", ownedLegacy)
                        .session(otherTeacher)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courseId": %d}
                                """.formatted(otherCourse)))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/teacher/questions/{questionId}/course", ownedLegacy)
                        .session(teacher)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courseId": %d}
                                """.formatted(otherCourse)))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/teacher/questions/{questionId}/course", otherLegacy)
                        .session(otherTeacher)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courseId": %d}
                                """.formatted(teacherCourse)))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/teacher/questions")
                        .session(teacher)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(questionPayload("Global creation", true)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Course-scoped question creation requires an owned course"));
        mockMvc.perform(post("/api/v1/teacher/questions")
                        .session(teacher)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(questionPayload("   ", true)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"));
        mockMvc.perform(post("/api/v1/teacher/courses/{courseId}/questions", teacherCourse)
                        .session(teacher)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(questionPayload("   ", true)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"));
        mockMvc.perform(post("/api/v1/teacher/courses/{courseId}/questions", teacherCourse)
                        .session(teacher)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "prompt": "Missing required fields",
                                  "exam": " ",
                                  "topic": "",
                                  "subtopic": "Addition",
                                  "difficulty": "EASY",
                                  "correctAnswer": "5/6",
                                  "explanation": "Because."
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"));

        when(aiClient.isConfigured()).thenReturn(false);
        mockMvc.perform(post("/api/v1/teacher/courses/{courseId}/questions", teacherCourse)
                        .session(teacher)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(questionPayload("Needs enrichment", false)))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void teacherPerformanceIsScopedToOwnedCoursesAndStudents() throws Exception {
        MockHttpSession teacher = login("demo_teacher");
        insertTeacher("other_teacher", "Other Teacher");
        MockHttpSession otherTeacher = login("other_teacher");
        MockHttpSession studentOne = login("demo_student_1");
        MockHttpSession studentTwo = login("demo_student_2");
        long teacherCourse = createCourse(teacher, "Owned Course", EXAM);
        long otherCourse = createCourse(otherTeacher, "Other Course", EXAM);
        assignCourse(studentOne, teacherCourse);
        assignCourse(studentTwo, otherCourse);
        long studentOneId = userId("demo_student_1");
        long studentTwoId = userId("demo_student_2");

        mockMvc.perform(get("/api/v1/teacher/students").session(teacher))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].studentId").value(studentOneId));
        mockMvc.perform(get("/api/v1/teacher/students")
                        .param("courseId", String.valueOf(otherCourse))
                        .session(teacher))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(
                        "/api/v1/teacher/students/{studentId}/performance",
                        studentTwoId)
                        .session(teacher))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(
                        "/api/v1/teacher/students/{studentId}/performance",
                        studentOneId)
                        .session(teacher))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("demo_student_1"));

        mockMvc.perform(get("/api/v1/teacher/students").session(otherTeacher))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].studentId").value(studentTwoId));
        mockMvc.perform(get(
                        "/api/v1/teacher/students/{studentId}/performance",
                        studentOneId)
                        .session(otherTeacher))
                .andExpect(status().isForbidden());
    }

    @Test
    void teacherPerformanceAndAiContextExcludeOtherTeachersRestrictedHistory() throws Exception {
        MockHttpSession teacherA = login("demo_teacher");
        insertTeacher("other_teacher", "Other Teacher");
        MockHttpSession teacherB = login("other_teacher");
        MockHttpSession student = login("demo_student_1");
        long studentId = userId("demo_student_1");
        long courseA = createCourse(teacherA, "Teacher A Course", EXAM);
        long courseB = createCourse(teacherB, "Teacher B Course", EXAM);
        long questionB = createCustomCourseQuestion(
                teacherB,
                courseB,
                "SECRET_B_PROMPT",
                "60",
                "geometry.angle_sum_error"
        );
        long baseQuestionA = createCustomCourseQuestion(
                teacherA,
                courseA,
                "AUTHORIZED_A_PROMPT",
                "5/6",
                "arithmetic.denominator_addition"
        );

        assignCourse(student, courseB);
        MvcResult attemptBResult = mockMvc.perform(post("/api/v1/attempts")
                        .session(student)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "questionId": %d,
                                  "answer": "SECRET_B_ANSWER",
                                  "reasoning": "SECRET_B_REASONING",
                                  "confidence": 5,
                                  "timeTakenSeconds": 99
                                }
                                """.formatted(questionB)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.correct").value(false))
                .andReturn();
        long attemptBId = jsonLong(attemptBResult, "$.id");
        mockMvc.perform(post("/api/v1/attempts/{attemptId}/confirm-analysis", attemptBId)
                        .session(student)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"confirmedMisconceptionKey": "geometry.angle_sum_error"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.status").value("CONFIRMED"));

        assignCourse(student, courseA);

        MvcResult hiddenPerformance = mockMvc.perform(get(
                        "/api/v1/teacher/students/{studentId}/performance",
                        studentId)
                        .session(teacherA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalAttempts").value(0))
                .andExpect(jsonPath("$.correctAttempts").value(0))
                .andExpect(jsonPath("$.accuracyPercent").value(0.0))
                .andExpect(jsonPath("$.averageConfidence").value(0.0))
                .andExpect(jsonPath("$.averageTimeTakenSeconds").value(0.0))
                .andExpect(jsonPath("$.confirmedMisconceptionCount").value(0))
                .andExpect(jsonPath("$.confirmedRecordCount").value(0))
                .andExpect(jsonPath("$.masteredMisconceptionCount").value(0))
                .andExpect(jsonPath("$.recentAttempts.length()").value(0))
                .andReturn();
        assertThat(hiddenPerformance.getResponse().getContentAsString())
                .doesNotContain("SECRET_B_PROMPT")
                .doesNotContain("SECRET_B_ANSWER")
                .doesNotContain("SECRET_B_REASONING")
                .doesNotContain("geometry.angle_sum_error")
                .doesNotContain("\"questionId\":" + questionB);

        mockMvc.perform(get("/api/v1/teacher/students").session(teacherA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].studentId").value(studentId))
                .andExpect(jsonPath("$[0].totalAttempts").value(0))
                .andExpect(jsonPath("$[0].confirmedMisconceptionCount").value(0))
                .andExpect(jsonPath("$[0].recentAttempts.length()").value(0));

        mockMvc.perform(post("/api/v1/attempts")
                        .session(student)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "questionId": %d,
                                  "answer": "1/6",
                                  "reasoning": "AUTHORIZED_A_REASONING",
                                  "confidence": 4,
                                  "timeTakenSeconds": 20
                                }
                                """.formatted(baseQuestionA)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.correct").value(false));

        MvcResult scopedPerformance = mockMvc.perform(get(
                        "/api/v1/teacher/students/{studentId}/performance",
                        studentId)
                        .session(teacherA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalAttempts").value(1))
                .andExpect(jsonPath("$.correctAttempts").value(0))
                .andExpect(jsonPath("$.accuracyPercent").value(0.0))
                .andExpect(jsonPath("$.averageConfidence").value(4.0))
                .andExpect(jsonPath("$.averageTimeTakenSeconds").value(20.0))
                .andExpect(jsonPath("$.confirmedMisconceptionCount").value(0))
                .andExpect(jsonPath("$.confirmedRecordCount").value(0))
                .andExpect(jsonPath("$.recentAttempts.length()").value(1))
                .andExpect(jsonPath("$.recentAttempts[0].questionId")
                        .value(baseQuestionA))
                .andReturn();
        assertThat(scopedPerformance.getResponse().getContentAsString())
                .doesNotContain("SECRET_B_PROMPT")
                .doesNotContain("SECRET_B_ANSWER")
                .doesNotContain("SECRET_B_REASONING")
                .doesNotContain("geometry.angle_sum_error")
                .doesNotContain("\"questionId\":" + questionB);

        mockMvc.perform(get("/api/v1/students/me/performance").session(student))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalAttempts").value(2))
                .andExpect(jsonPath("$.confirmedMisconceptionCount").value(1))
                .andExpect(jsonPath("$.confirmedRecordCount").value(1))
                .andExpect(jsonPath("$.misconceptions[0].misconceptionKey")
                        .value("geometry.angle_sum_error"))
                .andExpect(jsonPath("$.recentAttempts.length()").value(2));

        mockMvc.perform(get(
                        "/api/v1/teacher/students/{studentId}/performance",
                        studentId)
                        .session(teacherB))
                .andExpect(status().isForbidden());

        when(aiClient.chat(
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString()
        )).thenReturn("""
                {
                  "prompt": "What is 1/3 + 1/4?",
                  "options": ["7/12", "2/7", "1/7", "2/12"],
                  "correctOptionIndex": 0,
                  "explanation": "Use a common denominator of 12.",
                  "difficulty": "EASY",
                  "misconceptionKey": "arithmetic.denominator_addition",
                  "rationale": "Targets the student's demonstrated mistake."
                }
                """);
        mockMvc.perform(post(
                        "/api/v1/teacher/courses/{courseId}/questions/{questionId}/ai-variant",
                        courseA,
                        baseQuestionA)
                        .session(teacherA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"studentId": %d}
                                """.formatted(studentId)))
                .andExpect(status().isCreated());

        ArgumentCaptor<String> systemPrompt = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> userPrompt = ArgumentCaptor.forClass(String.class);
        verify(aiClient).chat(systemPrompt.capture(), userPrompt.capture());
        assertThat(userPrompt.getValue())
                .contains("AUTHORIZED_A_PROMPT", "AUTHORIZED_A_REASONING")
                .doesNotContain("SECRET_B_PROMPT")
                .doesNotContain("SECRET_B_ANSWER")
                .doesNotContain("SECRET_B_REASONING")
                .doesNotContain("geometry.angle_sum_error")
                .contains("Confirmed conceptual misconceptions: none confirmed yet.");
    }

    private List<Long> listedQuestionIds(MockHttpSession session, String exam) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/questions")
                        .param("exam", exam)
                        .param("limit", "50")
                        .session(session))
                .andExpect(status().isOk())
                .andReturn();
        return jsonLongs(result, "$[*].id");
    }

    private List<Long> adaptiveQuestionIds(MockHttpSession session) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/questions/adaptive")
                        .param("limit", "50")
                        .session(session))
                .andExpect(status().isOk())
                .andReturn();
        return jsonLongs(result, "$[*].id");
    }

    private String questionPayload(String prompt, boolean includeExplanation) {
        String explanation = includeExplanation
                ? ",\n  \"explanation\": \"Use a common denominator.\""
                : "";
        return """
                {
                  "prompt": "%s",
                  "exam": "%s",
                  "topic": "Fractions",
                  "subtopic": "Addition",
                  "difficulty": "EASY",
                  "answerType": "EXACT",
                  "correctAnswer": "5/6"%s
                }
                """.formatted(prompt, EXAM, explanation);
    }

    private long createCourse(MockHttpSession teacher, String name, String exam) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/teacher/courses")
                        .session(teacher)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "%s",
                                  "exam": "%s"
                                }
                                """.formatted(name, exam)))
                .andExpect(status().isCreated())
                .andReturn();
        return jsonLong(result, "$.id");
    }

    private long createCourseQuestion(
            MockHttpSession teacher,
            long courseId,
            String prompt
    ) throws Exception {
        MvcResult result = mockMvc.perform(post(
                        "/api/v1/teacher/courses/{courseId}/questions", courseId)
                        .session(teacher)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(questionPayload(prompt, true)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.visibility").value("RESTRICTED"))
                .andExpect(jsonPath("$.courseId").value(courseId))
                .andReturn();
        return jsonLong(result, "$.id");
    }

    private long createCustomCourseQuestion(
            MockHttpSession teacher,
            long courseId,
            String prompt,
            String correctAnswer,
            String misconceptionKey
    ) throws Exception {
        MvcResult result = mockMvc.perform(post(
                        "/api/v1/teacher/courses/{courseId}/questions", courseId)
                        .session(teacher)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "prompt": "%s",
                                  "exam": "%s",
                                  "topic": "Fractions",
                                  "subtopic": "Addition",
                                  "difficulty": "EASY",
                                  "answerType": "EXACT",
                                  "correctAnswer": "%s",
                                  "explanation": "Because.",
                                  "primaryMisconceptionKey": "%s"
                                }
                                """.formatted(prompt, EXAM, correctAnswer, misconceptionKey)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.visibility").value("RESTRICTED"))
                .andExpect(jsonPath("$.courseId").value(courseId))
                .andReturn();
        return jsonLong(result, "$.id");
    }

    private void assignCourse(MockHttpSession student, long courseId) throws Exception {
        mockMvc.perform(put("/api/v1/students/me/course")
                        .session(student)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courseId": %d}
                                """.formatted(courseId)))
                .andExpect(status().isOk());
    }

    private long insertLegacyGlobalQuestion(String username, String prompt) {
        Long teacherId = userId(username);
        return jdbcTemplate.queryForObject("""
                INSERT INTO question (
                    external_key, exam, topic, subtopic, difficulty, prompt,
                    answer_type, correct_answer, explanation,
                    primary_misconception_key, active, visibility, created_by,
                    generated_by_ai
                ) VALUES (?, ?, 'Fractions', 'Addition', 'EASY', ?,
                          'EXACT', '5/6', 'Use a common denominator.',
                          'general.unclassified_error', TRUE, 'RESTRICTED', ?, FALSE)
                RETURNING id
                """, Long.class, "legacy-" + UUID.randomUUID(), EXAM, prompt, teacherId);
    }

    private void insertTeacher(String username, String displayName) {
        jdbcTemplate.update("""
                INSERT INTO app_user (username, display_name, role, created_at)
                VALUES (?, ?, 'TEACHER', CURRENT_TIMESTAMP)
                """, username, displayName);
    }

    private String attemptPayload(long questionId) {
        return """
                {
                  "questionId": %d,
                  "answer": "5/6",
                  "reasoning": "I used a common denominator.",
                  "confidence": 4,
                  "timeTakenSeconds": 12
                }
                """.formatted(questionId);
    }

    private MockHttpSession login(String username) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/demo-login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%s"}
                                """.formatted(username)))
                .andExpect(status().isOk())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private long userId(String username) {
        Long id = jdbcTemplate.queryForObject(
                "SELECT id FROM app_user WHERE username = ?",
                Long.class,
                username
        );
        if (id == null) {
            throw new IllegalStateException("Missing app user " + username);
        }
        return id;
    }

    private long jsonLong(MvcResult result, String path) throws Exception {
        return ((Number) JsonPath.read(
                result.getResponse().getContentAsString(),
                path
        )).longValue();
    }

    private List<Long> jsonLongs(MvcResult result, String path) throws Exception {
        List<Number> values = JsonPath.read(
                result.getResponse().getContentAsString(),
                path
        );
        return values.stream().map(Number::longValue).toList();
    }
}
