package com.mistakemap.performance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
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
class TeacherQuestionAndPerformanceWorkflowIntegrationTest {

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

    @Test
    void teacherCreatesCourseQuestionAndStudentsOnlySeeOwnPerformance() throws Exception {
        MockHttpSession teacherSession = login("demo_teacher");
        long courseId = createCourse(teacherSession, "Foundation Course", "FOUNDATION");
        MockHttpSession studentOneSession = login("demo_student_1");
        MockHttpSession studentTwoSession = login("demo_student_2");
        assignCourse(studentOneSession, courseId);
        assignCourse(studentTwoSession, courseId);

        MvcResult createdResult = mockMvc.perform(post(
                        "/api/v1/teacher/courses/{courseId}/questions", courseId)
                        .session(teacherSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "prompt": "What is 2 + 2? Answer with an integer.",
                                  "exam": "FOUNDATION",
                                  "topic": "Arithmetic",
                                  "subtopic": "Addition",
                                  "difficulty": "EASY",
                                  "answerType": "EXACT",
                                  "correctAnswer": "4",
                                  "explanation": "2 + 2 = 4."
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.correctAnswer").value("4"))
                .andExpect(jsonPath("$.primaryMisconceptionKey")
                        .value("ai.topic.arithmetic"))
                .andExpect(jsonPath("$.createdBy").isNumber())
                .andExpect(jsonPath("$.courseId").value(courseId))
                .andExpect(jsonPath("$.visibility").value("RESTRICTED"))
                .andReturn();
        long questionId = ((Number) JsonPath.read(
                createdResult.getResponse().getContentAsString(), "$.id"
        )).longValue();

        mockMvc.perform(get("/api/v1/teacher/questions").session(teacherSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(questionId))
                .andExpect(jsonPath("$[0].correctAnswer").value("4"));

        mockMvc.perform(post("/api/v1/teacher/questions")
                        .session(studentOneSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "prompt": "Should be forbidden",
                                  "exam": "FOUNDATION",
                                  "topic": "Arithmetic",
                                  "subtopic": "Addition",
                                  "difficulty": "EASY",
                                  "correctAnswer": "4",
                                  "explanation": "n/a"
                                }
                                """))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/teacher/students").session(studentOneSession))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/students/me/performance").session(teacherSession))
                .andExpect(status().isForbidden());

        MvcResult attemptResult = mockMvc.perform(post("/api/v1/attempts")
                        .session(studentOneSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "questionId": %d,
                                  "answer": "5",
                                  "reasoning": "I guessed.",
                                  "confidence": 2,
                                  "timeTakenSeconds": 12
                                }
                                """.formatted(questionId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.correct").value(false))
                .andExpect(jsonPath("$.analysis.proposed.key")
                        .value("ai.topic.arithmetic"))
                .andReturn();
        long attemptId = ((Number) JsonPath.read(
                attemptResult.getResponse().getContentAsString(), "$.id"
        )).longValue();

        String proposedQuestionsBody = mockMvc.perform(
                        get("/api/v1/students/me/course/questions").session(studentOneSession))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        java.util.List<String> proposedStatuses = JsonPath.read(
                proposedQuestionsBody,
                "$[?(@.id == " + questionId + ")].analysis.status"
        );
        assertThat(proposedStatuses).containsExactly("PROPOSED");
        mockMvc.perform(get("/api/v1/students/me/performance").session(studentOneSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmedMisconceptionCount").value(0))
                .andExpect(jsonPath("$.misconceptions.length()").value(0));

        mockMvc.perform(post("/api/v1/attempts/{attemptId}/confirm-analysis", attemptId)
                        .session(studentOneSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"confirmedMisconceptionKey": "ai.topic.arithmetic"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.status").value("CONFIRMED"));

        String acceptedQuestionsBody = mockMvc.perform(
                        get("/api/v1/students/me/course/questions").session(studentOneSession))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        java.util.List<String> acceptedStatuses = JsonPath.read(
                acceptedQuestionsBody,
                "$[?(@.id == " + questionId + ")].analysis.status"
        );
        assertThat(acceptedStatuses).containsExactly("CONFIRMED");

        mockMvc.perform(get("/api/v1/students/me/performance").session(studentOneSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("demo_student_1"))
                .andExpect(jsonPath("$.totalAttempts").value(1))
                .andExpect(jsonPath("$.correctAttempts").value(0))
                .andExpect(jsonPath("$.marks").value(0))
                .andExpect(jsonPath("$.percentage").value(0.0))
                .andExpect(jsonPath("$.averageConfidence").value(2.0))
                .andExpect(jsonPath("$.averageTimeTakenSeconds").value(12.0))
                .andExpect(jsonPath("$.confirmedMisconceptionCount").value(1))
                .andExpect(jsonPath("$.misconceptions[0].misconceptionKey")
                        .value("ai.topic.arithmetic"))
                .andExpect(jsonPath("$.recentAttempts[0].questionId").value(questionId));

        mockMvc.perform(get("/api/v1/students/me/performance").session(studentTwoSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("demo_student_2"))
                .andExpect(jsonPath("$.totalAttempts").value(0))
                .andExpect(jsonPath("$.recentAttempts.length()").value(0));

        MvcResult studentsResult = mockMvc.perform(
                        get("/api/v1/teacher/students").session(teacherSession))
                .andExpect(status().isOk())
                .andReturn();
        String studentsJson = studentsResult.getResponse().getContentAsString();
        assertThat(JsonPath.<java.util.List<?>>read(studentsJson, "$")).hasSize(2);
        java.util.List<?> studentIds = JsonPath.read(
                studentsJson,
                "$[?(@.username == 'demo_student_1')].studentId"
        );
        long studentOneId = ((Number) studentIds.get(0)).longValue();

        mockMvc.perform(get("/api/v1/teacher/students/{studentId}/performance", studentOneId)
                        .session(teacherSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("demo_student_1"))
                .andExpect(jsonPath("$.totalAttempts").value(1))
                .andExpect(jsonPath("$.misconceptions[0].misconceptionKey")
                        .value("ai.topic.arithmetic"))
                .andExpect(jsonPath("$.misconceptions[0].description").isNotEmpty());
        java.util.List<String> teacherListKeys = JsonPath.read(
                studentsJson,
                "$[?(@.username == 'demo_student_1')].misconceptions[0].misconceptionKey"
        );
        assertThat(teacherListKeys).containsExactly("ai.topic.arithmetic");

        mockMvc.perform(get("/api/v1/teacher/students/{studentId}/performance", studentOneId)
                        .session(studentTwoSession))
                .andExpect(status().isForbidden());
    }

    private long createCourse(
            MockHttpSession teacherSession,
            String name,
            String exam
    ) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/teacher/courses")
                        .session(teacherSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "%s",
                                  "exam": "%s"
                                }
                                """.formatted(name, exam)))
                .andExpect(status().isCreated())
                .andReturn();
        return ((Number) JsonPath.read(
                result.getResponse().getContentAsString(), "$.id"
        )).longValue();
    }

    private void assignCourse(MockHttpSession studentSession, long courseId)
            throws Exception {
        mockMvc.perform(put("/api/v1/students/me/course")
                        .session(studentSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courseId": %d}
                                """.formatted(courseId)))
                .andExpect(status().isOk());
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
