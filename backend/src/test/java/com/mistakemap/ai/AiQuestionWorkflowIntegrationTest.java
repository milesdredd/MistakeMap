package com.mistakemap.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.concurrent.atomic.AtomicBoolean;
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
import org.springframework.transaction.support.TransactionSynchronizationManager;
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
class AiQuestionWorkflowIntegrationTest {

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
    void resetMock() {
        reset(aiClient);
        when(aiClient.isConfigured()).thenReturn(true);
    }

    @Test
    void teacherGeneratesStudentSpecificAdaptedQuestionFromMistakes() throws Exception {
        MockHttpSession teacher = login("demo_teacher");
        MockHttpSession student = login("demo_student_1");
        long studentId = userId("demo_student_1");

        long courseId = createCourse(teacher);
        assignCourse(student, courseId);
        long baseQuestionId = createBaseQuestion(teacher, courseId);

        mockMvc.perform(post("/api/v1/attempts")
                        .session(student)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "questionId": %d,
                                  "answer": "1/6",
                                  "reasoning": "I added the denominators directly.",
                                  "confidence": 2,
                                  "timeTakenSeconds": 24
                                }
                                """.formatted(baseQuestionId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.correct").value(false));

        when(aiClient.chat(anyString(), anyString())).thenReturn("""
                ```json
                {
                  "prompt": "What is 1/3 + 1/4?",
                  "options": ["7/12", "2/7", "1/7", "2/12"],
                  "correctOptionIndex": 0,
                  "explanation": "Use a common denominator of 12: 4/12 + 3/12 = 7/12.",
                  "difficulty": "EASY",
                  "misconceptionKey": "arithmetic.denominator_addition",
                  "rationale": "Fresh denominators target the student's tendency to add denominators directly."
                }
                ```""");

        mockMvc.perform(post(
                        "/api/v1/teacher/courses/{courseId}/questions/{questionId}/ai-variant",
                        courseId,
                        baseQuestionId)
                        .session(teacher)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"studentId": %d}
                                """.formatted(studentId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.courseId").value(courseId))
                .andExpect(jsonPath("$.prompt").value("What is 1/3 + 1/4?"))
                .andExpect(jsonPath("$.options.length()").value(4))
                .andExpect(jsonPath("$.correctAnswer").value("7/12"))
                .andExpect(jsonPath("$.answerType").value("MCQ"))
                .andExpect(jsonPath("$.generatedByAi").value(true))
                .andExpect(jsonPath("$.parentQuestionId").value(baseQuestionId))
                .andExpect(jsonPath("$.targetStudentId").value(studentId))
                .andExpect(jsonPath("$.aiRationale").value(
                        "Fresh denominators target the student's tendency to add denominators directly."));

        ArgumentCaptor<String> systemPrompt = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> userPrompt = ArgumentCaptor.forClass(String.class);
        verify(aiClient).chat(systemPrompt.capture(), userPrompt.capture());
        assertThat(userPrompt.getValue())
                .contains("What is 1/2 + 1/3?")
                .contains("I added the denominators directly.")
                .contains("1/6")
                .contains("STUDENT MISTAKE PROFILE");

        mockMvc.perform(get("/api/v1/teacher/courses/{courseId}/questions", courseId)
                        .session(teacher))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(baseQuestionId))
                .andExpect(jsonPath("$[1].generatedByAi").value(true))
                .andExpect(jsonPath("$[1].targetStudentId").value(studentId));

        mockMvc.perform(get("/api/v1/students/me/course/questions").session(student))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[1].prompt").value("What is 1/3 + 1/4?"))
                .andExpect(jsonPath("$[1].generatedByAi").value(true))
                .andExpect(jsonPath("$[1].correctAnswer").doesNotExist());

        MockHttpSession otherStudent = login("demo_student_2");
        assignCourse(otherStudent, courseId);
        mockMvc.perform(get("/api/v1/students/me/course/questions").session(otherStudent))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(baseQuestionId))
                .andExpect(jsonPath("$[0].generatedByAi").value(false));
    }

    @Test
    void rejectsStudentNotSubscribedToCourse() throws Exception {
        MockHttpSession teacher = login("demo_teacher");
        long courseId = createCourse(teacher);
        long baseQuestionId = createBaseQuestion(teacher, courseId);
        long otherStudentId = userId("demo_student_2");

        mockMvc.perform(post(
                        "/api/v1/teacher/courses/{courseId}/questions/{questionId}/ai-variant",
                        courseId,
                        baseQuestionId)
                        .session(teacher)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"studentId": %d}
                                """.formatted(otherStudentId)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void mapsProviderFailureToBadGateway() throws Exception {
        MockHttpSession teacher = login("demo_teacher");
        VariantSetup setup = prepareVariant(teacher);
        when(aiClient.chat(anyString(), anyString()))
                .thenThrow(new AiException(502, "AI provider is unavailable", null));

        mockMvc.perform(post(
                        "/api/v1/teacher/courses/{courseId}/questions/{questionId}/ai-variant",
                        setup.courseId(),
                        setup.questionId())
                        .session(teacher)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"studentId": %d}
                                """.formatted(setup.studentId())))
                .andExpect(status().isBadGateway());
    }

    @Test
    void mapsProviderUnavailableToServiceUnavailable() throws Exception {
        MockHttpSession teacher = login("demo_teacher");
        VariantSetup setup = prepareVariant(teacher);
        when(aiClient.chat(anyString(), anyString()))
                .thenThrow(new AiException(503, "AI provider is unavailable", null));

        mockMvc.perform(post(
                        "/api/v1/teacher/courses/{courseId}/questions/{questionId}/ai-variant",
                        setup.courseId(),
                        setup.questionId())
                        .session(teacher)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"studentId": %d}
                                """.formatted(setup.studentId())))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void unconfiguredProviderReturnsServiceUnavailableWithoutCallingProvider() throws Exception {
        MockHttpSession teacher = login("demo_teacher");
        VariantSetup setup = prepareVariant(teacher);
        when(aiClient.isConfigured()).thenReturn(false);

        mockMvc.perform(post(
                        "/api/v1/teacher/courses/{courseId}/questions/{questionId}/ai-variant",
                        setup.courseId(),
                        setup.questionId())
                        .session(teacher)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"studentId": %d}
                                """.formatted(setup.studentId())))
                .andExpect(status().isServiceUnavailable());

        verify(aiClient, never()).chat(anyString(), anyString());
    }

    @Test
    void providerCallRunsOutsideAnyActiveSpringTransaction() throws Exception {
        MockHttpSession teacher = login("demo_teacher");
        VariantSetup setup = prepareVariant(teacher);
        AtomicBoolean transactionActive = new AtomicBoolean(true);
        when(aiClient.chat(anyString(), anyString())).thenAnswer(invocation -> {
            transactionActive.set(TransactionSynchronizationManager.isActualTransactionActive());
            return """
                    {
                      "prompt": "What is 1/3 + 1/5?",
                      "options": ["8/15", "2/8", "1/8", "2/15"],
                      "correctOptionIndex": 0,
                      "explanation": "Use a common denominator of 15.",
                      "difficulty": "EASY",
                      "misconceptionKey": "arithmetic.denominator_addition",
                      "rationale": "Targets adding denominators directly."
                    }
                    """;
        });

        mockMvc.perform(post(
                        "/api/v1/teacher/courses/{courseId}/questions/{questionId}/ai-variant",
                        setup.courseId(),
                        setup.questionId())
                        .session(teacher)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"studentId": %d}
                                """.formatted(setup.studentId())))
                .andExpect(status().isCreated());

        assertThat(transactionActive).isFalse();
    }

    private VariantSetup prepareVariant(MockHttpSession teacher) throws Exception {
        long courseId = createCourse(teacher);
        MockHttpSession student = login("demo_student_1");
        assignCourse(student, courseId);
        long baseQuestionId = createBaseQuestion(teacher, courseId);
        return new VariantSetup(courseId, baseQuestionId, userId("demo_student_1"));
    }

    private record VariantSetup(long courseId, long questionId, long studentId) {
    }

    private long createCourse(MockHttpSession teacher) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/teacher/courses")
                        .session(teacher)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "AI Fractions Course",
                                  "exam": "JEE_ADVANCED",
                                  "topics": ["Fractions"]
                                }
                                """))
                .andExpect(status().isCreated())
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

    private long createBaseQuestion(MockHttpSession teacher, long courseId) throws Exception {
        MvcResult result = mockMvc.perform(post(
                        "/api/v1/teacher/courses/{courseId}/questions", courseId)
                        .session(teacher)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "prompt": "What is 1/2 + 1/3?",
                                  "exam": "JEE_ADVANCED",
                                  "topic": "Fractions",
                                  "subtopic": "Addition",
                                  "difficulty": "EASY",
                                  "options": ["5/6", "1/6", "2/5", "1/5"],
                                  "correctOptionIndex": 0,
                                  "explanation": "Use a common denominator.",
                                  "primaryMisconceptionKey": "arithmetic.denominator_addition"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        return jsonLong(result, "$.id");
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
}
