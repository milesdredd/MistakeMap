package com.mistakemap.course;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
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
class CourseWorkflowIntegrationTest {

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
    void teacherCreatesCourseStudentSubscribesAndAdaptiveIsCourseScoped() throws Exception {
        MockHttpSession teacherSession = login("demo_teacher");
        MockHttpSession studentSession = login("demo_student_1");

        mockMvc.perform(post("/api/v1/teacher/courses")
                        .session(studentSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Forbidden course",
                                  "exam": "JEE_ADVANCED"
                                }
                                """))
                .andExpect(status().isForbidden());

        MvcResult createdResult = mockMvc.perform(post("/api/v1/teacher/courses")
                        .session(teacherSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "JEE Advanced Foundation",
                                  "description": "Fractions, probability and geometry drills",
                                  "exam": "JEE_ADVANCED",
                                  "duration": "12 weeks",
                                  "startTiming": "2026-12-20T10:00:00Z",
                                  "classTiming": "Mon/Wed 6:00 PM - 7:30 PM",
                                  "examDetails": "Weekly quizzes and a final mock test",
                                  "detailsMarkdown": "## Course plan\\n\\n- Fractions\\n- Probability\\n\\n**Exam:** final mock",
                                  "topics": ["Fractions", "Probability", "Geometry"]
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("JEE Advanced Foundation"))
                .andExpect(jsonPath("$.exam").value("JEE_ADVANCED"))
                .andExpect(jsonPath("$.duration").value("12 weeks"))
                .andExpect(jsonPath("$.startTiming").isNotEmpty())
                .andExpect(jsonPath("$.classTiming").value("Mon/Wed 6:00 PM - 7:30 PM"))
                .andExpect(jsonPath("$.examDetails").value("Weekly quizzes and a final mock test"))
                .andExpect(jsonPath("$.detailsMarkdown").isNotEmpty())
                .andExpect(jsonPath("$.topics.length()").value(3))
                .andExpect(jsonPath("$.topics[0]").value("Fractions"))
                .andExpect(jsonPath("$.subscribedStudentCount").value(0))
                .andReturn();
        long courseId = ((Number) JsonPath.read(
                createdResult.getResponse().getContentAsString(), "$.id"
        )).longValue();

        mockMvc.perform(put("/api/v1/teacher/courses/{courseId}", courseId)
                        .session(teacherSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "JEE Advanced Foundation",
                                  "description": "Fractions, probability and geometry drills",
                                  "exam": "JEE_ADVANCED",
                                  "duration": "12 weeks",
                                  "startTiming": "2026-12-21T10:00:00Z",
                                  "classTiming": "Mon/Wed 6:00 PM - 7:30 PM",
                                  "examDetails": "Weekly quizzes and a final mock test",
                                  "detailsMarkdown": "## Updated plan",
                                  "topics": ["Fractions", "Probability"]
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.startTiming").isNotEmpty())
                .andExpect(jsonPath("$.detailsMarkdown").value("## Updated plan"))
                .andExpect(jsonPath("$.topics.length()").value(2));

        mockMvc.perform(get("/api/v1/courses").session(studentSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(courseId));

        mockMvc.perform(get("/api/v1/students/me/profile").session(studentSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("demo_student_1"))
                .andExpect(jsonPath("$.currentCourse").doesNotExist())
                .andExpect(jsonPath("$.availableCourses[0].id").value(courseId));

        mockMvc.perform(put("/api/v1/students/me/course")
                        .session(teacherSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courseId": %d}
                                """.formatted(courseId)))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/v1/students/me/course")
                        .session(studentSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courseId": %d}
                                """.formatted(courseId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentCourse.id").value(courseId))
                .andExpect(jsonPath("$.currentCourse.name").value("JEE Advanced Foundation"));

        mockMvc.perform(get("/api/v1/students/me/profile").session(studentSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentCourse.id").value(courseId));

        mockMvc.perform(get("/api/v1/teacher/courses").session(teacherSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(courseId))
                .andExpect(jsonPath("$[0].subscribedStudentCount").value(1));

        // Course exam wins over any student-supplied exam filter.
        String adaptiveBody = mockMvc.perform(get("/api/v1/questions/adaptive")
                        .param("exam", "ISI_BSTAT")
                        .param("limit", "20")
                        .session(studentSession))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<String> exams = JsonPath.read(adaptiveBody, "$[*].exam");
        assertThat(exams).isNotEmpty().allMatch("JEE_ADVANCED"::equals);

        mockMvc.perform(post("/api/v1/teacher/courses/{courseId}/questions", courseId)
                        .session(studentSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "prompt": "Should be forbidden",
                                  "exam": "JEE_ADVANCED",
                                  "topic": "Fractions",
                                  "subtopic": "Addition",
                                  "difficulty": "EASY",
                                  "correctAnswer": "5/6",
                                  "explanation": "n/a"
                                }
                                """))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/teacher/courses/{courseId}/questions", courseId)
                        .session(teacherSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "prompt": "Invalid options question",
                                  "exam": "JEE_ADVANCED",
                                  "topic": "Fractions",
                                  "subtopic": "Addition",
                                  "difficulty": "EASY",
                                  "options": ["5/6", "1/5", "5/6", "2/3"],
                                  "correctOptionIndex": 0,
                                  "explanation": "Duplicates are rejected."
                                }
                                """))
                .andExpect(status().isBadRequest());

        MvcResult questionResult = mockMvc.perform(
                        post("/api/v1/teacher/courses/{courseId}/questions", courseId)
                                .session(teacherSession)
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
                                          "explanation": "Use a common denominator."
                                        }
                                        """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.courseId").value(courseId))
                .andExpect(jsonPath("$.exam").value("JEE_ADVANCED"))
                .andExpect(jsonPath("$.answerType").value("MCQ"))
                .andExpect(jsonPath("$.correctAnswer").value("5/6"))
                .andExpect(jsonPath("$.options.length()").value(4))
                .andExpect(jsonPath("$.options[0]").value("5/6"))
                .andReturn();
        long courseQuestionId = ((Number) JsonPath.read(
                questionResult.getResponse().getContentAsString(), "$.id"
        )).longValue();

        mockMvc.perform(get("/api/v1/teacher/courses/{courseId}/questions", courseId)
                        .session(teacherSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(courseQuestionId))
                .andExpect(jsonPath("$[0].correctAnswer").value("5/6"))
                .andExpect(jsonPath("$[0].options.length()").value(4));

        mockMvc.perform(get("/api/v1/students/me/course/questions").session(studentSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(courseQuestionId))
                .andExpect(jsonPath("$[0].prompt").value("What is 1/2 + 1/3?"))
                .andExpect(jsonPath("$[0].answerType").value("MCQ"))
                .andExpect(jsonPath("$[0].options.length()").value(4))
                .andExpect(jsonPath("$[0].options[0]").value("5/6"))
                .andExpect(jsonPath("$[0].correctAnswer").doesNotExist());

        mockMvc.perform(post("/api/v1/attempts")
                        .session(studentSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "questionId": %d,
                                  "answer": "5/6",
                                  "reasoning": "I used a common denominator of 6.",
                                  "confidence": 4,
                                  "timeTakenSeconds": 18
                                }
                                """.formatted(courseQuestionId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.correct").value(true))
                .andExpect(jsonPath("$.confidence").value(4))
                .andExpect(jsonPath("$.reasoning")
                        .value("I used a common denominator of 6."));

        mockMvc.perform(get("/api/v1/teacher/courses/{courseId}/questions", courseId)
                        .session(studentSession))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/students/me/performance").session(studentSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.courseId").value(courseId))
                .andExpect(jsonPath("$.courseName").value("JEE Advanced Foundation"))
                .andExpect(jsonPath("$.courseExam").value("JEE_ADVANCED"));

        mockMvc.perform(get("/api/v1/teacher/students")
                        .param("courseId", String.valueOf(courseId))
                        .session(teacherSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].username").value("demo_student_1"))
                .andExpect(jsonPath("$[0].courseName").value("JEE Advanced Foundation"));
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
