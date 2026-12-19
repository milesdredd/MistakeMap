package com.mistakemap.course;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.mistakemap.ai.AiClient;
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
@SpringBootTest(properties = {
        "geniffy.sync.scheduler-enabled=false",
        "ai.api-key=test-key",
        "ai.model=test-model"
})
@AutoConfigureMockMvc
@Transactional
class TeacherAuthorizationIntegrationTest {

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
    void teacherCannotAccessOrModifyAnotherTeachersCourse() throws Exception {
        MockHttpSession owner = login("demo_teacher");
        long courseId = createCourse(owner, "Owner course");
        createCourseQuestion(owner, courseId, "Owner question");
        insertTeacher("other_teacher", "Other Teacher");
        MockHttpSession other = login("other_teacher");

        mockMvc.perform(put("/api/v1/teacher/courses/{courseId}", courseId)
                        .session(other)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Stolen course",
                                  "exam": "ELIGIBILITY_EXAM"
                                }
                                """))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/teacher/courses/{courseId}/questions", courseId)
                        .session(other))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/teacher/courses/{courseId}/questions", courseId)
                        .session(other)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(questionPayload("Question created by the wrong teacher")))
                .andExpect(status().isForbidden());

        mockMvc.perform(post(
                        "/api/v1/teacher/courses/{courseId}/questions/{questionId}/ai-variant",
                        courseId,
                        questionId(owner, courseId))
                        .session(other)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"studentId": %d}
                                """.formatted(userId("demo_student_1"))))
                .andExpect(status().isForbidden());

        verify(aiClient, never()).chat(anyString(), anyString());

        mockMvc.perform(get("/api/v1/teacher/courses/{courseId}/questions", courseId)
                        .session(owner))
                .andExpect(status().isOk());

        mockMvc.perform(put("/api/v1/teacher/courses/{courseId}", courseId)
                        .session(owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Owner course updated",
                                  "exam": "ELIGIBILITY_EXAM"
                                }
                                """))
                .andExpect(status().isOk());
    }

    @Test
    void globalTeacherQuestionListingOnlyContainsTheCurrentTeachersQuestions() throws Exception {
        MockHttpSession owner = login("demo_teacher");
        long ownerQuestionId = createGlobalQuestion(owner, "Owner-only question");

        insertTeacher("other_teacher", "Other Teacher");
        MockHttpSession other = login("other_teacher");
        long otherQuestionId = createGlobalQuestion(other, "Other teacher question");

        MvcResult ownerList = mockMvc.perform(get("/api/v1/teacher/questions").session(owner))
                .andExpect(status().isOk())
                .andReturn();
        List<Long> ownerIds = JsonPath.<List<Number>>read(
                ownerList.getResponse().getContentAsString(),
                "$[*].id"
        ).stream().map(Number::longValue).toList();
        assertThat(ownerIds).contains(ownerQuestionId);
        assertThat(ownerIds).doesNotContain(otherQuestionId);

        MvcResult otherList = mockMvc.perform(get("/api/v1/teacher/questions").session(other))
                .andExpect(status().isOk())
                .andReturn();
        List<Long> otherIds = JsonPath.<List<Number>>read(
                otherList.getResponse().getContentAsString(),
                "$[*].id"
        ).stream().map(Number::longValue).toList();
        assertThat(otherIds).contains(otherQuestionId);
        assertThat(otherIds).doesNotContain(ownerQuestionId);
    }

    private void insertTeacher(String username, String displayName) {
        jdbcTemplate.update(
                """
                INSERT INTO app_user (username, display_name, role)
                VALUES (?, ?, 'TEACHER')
                ON CONFLICT (username) DO NOTHING
                """,
                username,
                displayName
        );
    }

    private long createCourse(MockHttpSession teacher, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/teacher/courses")
                        .session(teacher)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "%s",
                                  "exam": "ELIGIBILITY_EXAM"
                                }
                                """.formatted(name)))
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
                        .content(questionPayload(prompt)))
                .andExpect(status().isCreated())
                .andReturn();
        return jsonLong(result, "$.id");
    }

    private long questionId(MockHttpSession teacher, long courseId) throws Exception {
        MvcResult result = mockMvc.perform(get(
                        "/api/v1/teacher/courses/{courseId}/questions", courseId)
                        .session(teacher))
                .andExpect(status().isOk())
                .andReturn();
        return ((Number) JsonPath.read(
                result.getResponse().getContentAsString(),
                "$[0].id"
        )).longValue();
    }

    private long createGlobalQuestion(MockHttpSession teacher, String prompt) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/teacher/questions")
                        .session(teacher)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "prompt": "%s",
                                  "exam": "ELIGIBILITY_EXAM",
                                  "topic": "Fractions",
                                  "subtopic": "Addition",
                                  "difficulty": "EASY",
                                  "correctAnswer": "5/6",
                                  "explanation": "Use a common denominator."
                                }
                                """.formatted(prompt)))
                .andExpect(status().isCreated())
                .andReturn();
        return jsonLong(result, "$.id");
    }

    private String questionPayload(String prompt) {
        return """
                {
                  "prompt": "%s",
                  "exam": "ELIGIBILITY_EXAM",
                  "topic": "Fractions",
                  "subtopic": "Addition",
                  "difficulty": "EASY",
                  "options": ["5/6", "1/6", "2/5", "1/5"],
                  "correctOptionIndex": 0,
                  "explanation": "Use a common denominator."
                }
                """.formatted(prompt);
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
