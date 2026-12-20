package com.mistakemap.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
class FlywayMigrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine")
            .withDatabaseName("mistakemap")
            .withUsername("mistakemap")
            .withPassword("mistakemap");

    @BeforeEach
    void migrate() {
        Flyway flyway = Flyway.configure()
                .dataSource(
                        POSTGRES.getJdbcUrl(),
                        POSTGRES.getUsername(),
                        POSTGRES.getPassword()
                )
                .locations("classpath:db/migration")
                .cleanDisabled(false)
                .load();
        flyway.clean();
        flyway.migrate();
    }

    @Test
    void migrationsApplyAndSeedCatalogAndQuestions() throws Exception {
        try (Connection connection = connection()) {
            assertThat(count(connection, "flyway_schema_history")).isEqualTo(17);
            assertThat(count(connection, "misconception_catalog")).isEqualTo(9);
            assertThat(count(connection, "question")).isEqualTo(8);
            assertThat(count(
                    connection,
                    "question WHERE visibility = 'PUBLIC_CATALOG'"
            )).isEqualTo(8);
            assertThat(count(
                    connection,
                    "question WHERE visibility = 'RESTRICTED'"
            )).isZero();
            assertThat(count(connection, "question_misconception")).isEqualTo(10);
            assertThat(count(connection, "app_user")).isEqualTo(3);
            assertThat(count(connection, "course")).isZero();
            assertThat(count(connection, "attempt")).isZero();
            assertThat(count(connection, "student_misconception")).isZero();
            assertThat(count(connection, "mastery_event")).isZero();
            assertThat(count(connection, "geniffy_memory_sync")).isZero();
        }
    }

    @Test
    void forwardMigrationBackfillsConfirmedMisconceptionsWithoutLosingRows() throws Exception {
        Flyway.configure()
                .dataSource(
                        POSTGRES.getJdbcUrl(),
                        POSTGRES.getUsername(),
                        POSTGRES.getPassword()
                )
                .locations("classpath:db/migration")
                .cleanDisabled(false)
                .load()
                .clean();
        Flyway.configure()
                .dataSource(
                        POSTGRES.getJdbcUrl(),
                        POSTGRES.getUsername(),
                        POSTGRES.getPassword()
                )
                .locations("classpath:db/migration")
                .target("4")
                .load()
                .migrate();

        long studentId;
        long questionId;
        long confirmedAttemptId;
        long unconfirmedAttemptId;
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT id FROM app_user WHERE username = 'demo_student_1'")) {
            try (ResultSet resultSet = statement.executeQuery()) {
                assertThat(resultSet.next()).isTrue();
                studentId = resultSet.getLong(1);
            }
            try (PreparedStatement question = connection.prepareStatement(
                    "SELECT id FROM question WHERE external_key = ?")) {
                question.setString(1, "fractions-denominator-addition");
                try (ResultSet resultSet = question.executeQuery()) {
                    assertThat(resultSet.next()).isTrue();
                    questionId = resultSet.getLong(1);
                }
            }
            try (PreparedStatement insertAttempt = connection.prepareStatement("""
                    INSERT INTO attempt (
                        student_id, question_id, submitted_answer, reasoning,
                        confidence, time_taken_seconds, correct, submitted_at,
                        idempotency_key
                    ) VALUES (?, ?, '2/5', 'legacy reasoning', 3, 10, FALSE, NOW(), ?)
                    RETURNING id
                    """)) {
                insertAttempt.setLong(1, studentId);
                insertAttempt.setLong(2, questionId);
                insertAttempt.setString(3, "legacy-confirmed");
                try (ResultSet resultSet = insertAttempt.executeQuery()) {
                    assertThat(resultSet.next()).isTrue();
                    confirmedAttemptId = resultSet.getLong(1);
                }
                insertAttempt.setString(3, "legacy-proposed");
                try (ResultSet resultSet = insertAttempt.executeQuery()) {
                    assertThat(resultSet.next()).isTrue();
                    unconfirmedAttemptId = resultSet.getLong(1);
                }
            }
            try (PreparedStatement insertMisconception = connection.prepareStatement("""
                    INSERT INTO student_misconception (
                        attempt_id, proposed_misconception_key,
                        confirmed_misconception_key, confirmation_state,
                        proposed_at, confirmed_at
                    ) VALUES (?, 'arithmetic.denominator_addition', ?, ?, NOW(), ?)
                    """)) {
                insertMisconception.setLong(1, confirmedAttemptId);
                insertMisconception.setString(2, "arithmetic.denominator_addition");
                insertMisconception.setString(3, "CONFIRMED");
                insertMisconception.setObject(4, java.time.OffsetDateTime.now());
                insertMisconception.executeUpdate();

                insertMisconception.setLong(1, unconfirmedAttemptId);
                insertMisconception.setString(2, null);
                insertMisconception.setString(3, "PROPOSED");
                insertMisconception.setObject(4, null);
                insertMisconception.executeUpdate();
            }
        }

        Flyway.configure()
                .dataSource(
                        POSTGRES.getJdbcUrl(),
                        POSTGRES.getUsername(),
                        POSTGRES.getPassword()
                )
                .locations("classpath:db/migration")
                .load()
                .migrate();

        try (Connection connection = connection()) {
            assertThat(count(connection, "student_misconception")).isEqualTo(2);
            assertThat(count(connection, "geniffy_memory_sync")).isEqualTo(1);
            try (PreparedStatement statement = connection.prepareStatement("""
                    SELECT sm.id, sync.status, sync.attempt_count
                    FROM student_misconception sm
                    JOIN geniffy_memory_sync sync ON sync.misconception_id = sm.id
                    WHERE sm.attempt_id = ?
                    """)) {
                statement.setLong(1, confirmedAttemptId);
                try (ResultSet resultSet = statement.executeQuery()) {
                    assertThat(resultSet.next()).isTrue();
                    assertThat(resultSet.getString("status")).isEqualTo("PENDING");
                    assertThat(resultSet.getInt("attempt_count")).isZero();
                }
            }
            try (PreparedStatement statement = connection.prepareStatement("""
                    SELECT COUNT(*)
                    FROM geniffy_memory_sync sync
                    JOIN student_misconception sm ON sm.id = sync.misconception_id
                    WHERE sm.attempt_id = ?
                    """)) {
                statement.setLong(1, unconfirmedAttemptId);
                try (ResultSet resultSet = statement.executeQuery()) {
                    assertThat(resultSet.next()).isTrue();
                    assertThat(resultSet.getInt(1)).isZero();
                }
            }
        }
    }

    @Test
    void forwardMigrationBackfillsMasteredTransitionsWithoutLosingConfirmedEvents()
            throws Exception {
        Flyway.configure()
                .dataSource(
                        POSTGRES.getJdbcUrl(),
                        POSTGRES.getUsername(),
                        POSTGRES.getPassword()
                )
                .locations("classpath:db/migration")
                .cleanDisabled(false)
                .load()
                .clean();
        Flyway.configure()
                .dataSource(
                        POSTGRES.getJdbcUrl(),
                        POSTGRES.getUsername(),
                        POSTGRES.getPassword()
                )
                .locations("classpath:db/migration")
                .target("5")
                .load()
                .migrate();

        long studentOneId;
        long studentTwoId;
        long firstQuestionId;
        long secondQuestionId;
        long wrongAttemptId;
        long beforeConfirmationAttemptId;
        long firstQualifyingAttemptId;
        long secondQualifyingAttemptId;
        java.time.OffsetDateTime confirmedAt = java.time.OffsetDateTime.parse(
                "2026-01-10T10:00:00Z"
        );
        java.time.OffsetDateTime beforeConfirmedAt = confirmedAt.minusMinutes(5);
        java.time.OffsetDateTime firstQualifiedAt = confirmedAt.plusMinutes(1);
        java.time.OffsetDateTime secondQualifiedAt = confirmedAt.plusMinutes(2);
        try (Connection connection = connection()) {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT id FROM app_user WHERE username = ?")) {
                statement.setString(1, "demo_student_1");
                try (ResultSet resultSet = statement.executeQuery()) {
                    assertThat(resultSet.next()).isTrue();
                    studentOneId = resultSet.getLong(1);
                }
                statement.setString(1, "demo_student_2");
                try (ResultSet resultSet = statement.executeQuery()) {
                    assertThat(resultSet.next()).isTrue();
                    studentTwoId = resultSet.getLong(1);
                }
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT id FROM question WHERE external_key = ?")) {
                statement.setString(1, "fractions-denominator-addition");
                try (ResultSet resultSet = statement.executeQuery()) {
                    assertThat(resultSet.next()).isTrue();
                    firstQuestionId = resultSet.getLong(1);
                }
                statement.setString(1, "fractions-targeted-common-denominator");
                try (ResultSet resultSet = statement.executeQuery()) {
                    assertThat(resultSet.next()).isTrue();
                    secondQuestionId = resultSet.getLong(1);
                }
            }
            beforeConfirmationAttemptId = insertAttempt(
                    connection,
                    studentOneId,
                    firstQuestionId,
                    true,
                    "legacy-before-confirmation",
                    beforeConfirmedAt
            );
            wrongAttemptId = insertAttempt(
                    connection,
                    studentOneId,
                    firstQuestionId,
                    false,
                    "legacy-confirmed-wrong",
                    confirmedAt
            );
            firstQualifyingAttemptId = insertAttempt(
                    connection,
                    studentOneId,
                    firstQuestionId,
                    true,
                    "legacy-qualifying-one",
                    firstQualifiedAt
            );
            secondQualifyingAttemptId = insertAttempt(
                    connection,
                    studentOneId,
                    secondQuestionId,
                    true,
                    "legacy-qualifying-two",
                    secondQualifiedAt
            );
            insertAttempt(
                    connection,
                    studentTwoId,
                    firstQuestionId,
                    true,
                    "legacy-second-student-one",
                    firstQualifiedAt
            );

            long secondStudentWrongAttemptId = insertAttempt(
                    connection,
                    studentTwoId,
                    firstQuestionId,
                    false,
                    "legacy-second-student-wrong",
                    confirmedAt
            );

            try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO student_misconception (
                        attempt_id, proposed_misconception_key,
                        confirmed_misconception_key, confirmation_state,
                        proposed_at, confirmed_at
                    ) VALUES (?, 'arithmetic.denominator_addition',
                              'arithmetic.denominator_addition', 'CONFIRMED', ?, ?)
                    """)) {
                for (long attemptId : new long[] {
                        wrongAttemptId,
                        secondStudentWrongAttemptId
                }) {
                    statement.setLong(1, attemptId);
                    statement.setObject(2, confirmedAt);
                    statement.setObject(3, confirmedAt);
                    statement.addBatch();
                }
                statement.executeBatch();
            }

            try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO mastery_event (
                        student_id, attempt_id, misconception_key,
                        event_type, created_at
                    ) VALUES (?, ?, 'arithmetic.denominator_addition', 'CONFIRMED', ?)
                    """)) {
                statement.setLong(1, studentOneId);
                statement.setLong(2, wrongAttemptId);
                statement.setObject(3, confirmedAt);
                statement.executeUpdate();
            }
        }

        Flyway.configure()
                .dataSource(
                        POSTGRES.getJdbcUrl(),
                        POSTGRES.getUsername(),
                        POSTGRES.getPassword()
                )
                .locations("classpath:db/migration")
                .load()
                .migrate();

        try (Connection connection = connection()) {
            assertThat(count(connection, "attempt")).isEqualTo(6);
            assertThat(count(connection, "student_misconception")).isEqualTo(2);
            assertThat(count(connection, "mastery_event")).isEqualTo(2);
            assertThat(count(
                    connection,
                    "mastery_event WHERE event_type = 'CONFIRMED'"
            )).isEqualTo(1);
            try (PreparedStatement statement = connection.prepareStatement("""
                    SELECT student_id, attempt_id, misconception_key, event_type
                    FROM mastery_event
                    WHERE event_type = 'MASTERED'
                    """)) {
                try (ResultSet resultSet = statement.executeQuery()) {
                    assertThat(resultSet.next()).isTrue();
                    assertThat(resultSet.getLong("student_id")).isEqualTo(studentOneId);
                    assertThat(resultSet.getLong("attempt_id"))
                            .isEqualTo(secondQualifyingAttemptId);
                    assertThat(resultSet.getString("misconception_key"))
                            .isEqualTo("arithmetic.denominator_addition");
                    assertThat(resultSet.getString("event_type")).isEqualTo("MASTERED");
                    assertThat(resultSet.next()).isFalse();
                }
            }
            assertThat(beforeConfirmationAttemptId)
                    .isNotEqualTo(firstQualifyingAttemptId)
                    .isNotEqualTo(secondQualifyingAttemptId);
            assertThat(count(
                    connection,
                    "mastery_event WHERE event_type = 'MASTERED' AND student_id = "
                            + studentTwoId
            )).isZero();
        }
    }

    @Test
    void visibilityMigrationBackfillsCatalogAndQuarantinesLegacyTeacherQuestions()
            throws Exception {
        Flyway.configure()
                .dataSource(
                        POSTGRES.getJdbcUrl(),
                        POSTGRES.getUsername(),
                        POSTGRES.getPassword()
                )
                .locations("classpath:db/migration")
                .cleanDisabled(false)
                .load()
                .clean();
        Flyway.configure()
                .dataSource(
                        POSTGRES.getJdbcUrl(),
                        POSTGRES.getUsername(),
                        POSTGRES.getPassword()
                )
                .locations("classpath:db/migration")
                .target("14")
                .load()
                .migrate();

        long legacyGlobalId;
        long courseQuestionId;
        long aiVariantId;
        long teacherId;
        long studentId;
        try (Connection connection = connection()) {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT id FROM app_user WHERE username = ?")) {
                statement.setString(1, "demo_teacher");
                try (ResultSet resultSet = statement.executeQuery()) {
                    assertThat(resultSet.next()).isTrue();
                    teacherId = resultSet.getLong(1);
                }
                statement.setString(1, "demo_student_1");
                try (ResultSet resultSet = statement.executeQuery()) {
                    assertThat(resultSet.next()).isTrue();
                    studentId = resultSet.getLong(1);
                }
            }
            Long courseId = jdbcTemplateReturningCourse(connection, teacherId);
            legacyGlobalId = insertQuestionBeforeVisibility(
                    connection,
                    "teacher-legacy-global",
                    teacherId,
                    null,
                    null,
                    false
            );
            courseQuestionId = insertQuestionBeforeVisibility(
                    connection,
                    "teacher-course-scoped",
                    teacherId,
                    courseId,
                    null,
                    false
            );
            aiVariantId = insertQuestionBeforeVisibility(
                    connection,
                    "ai-targeted-variant",
                    teacherId,
                    courseId,
                    studentId,
                    true
            );
        }

        Flyway.configure()
                .dataSource(
                        POSTGRES.getJdbcUrl(),
                        POSTGRES.getUsername(),
                        POSTGRES.getPassword()
                )
                .locations("classpath:db/migration")
                .load()
                .migrate();

        try (Connection connection = connection()) {
            assertThat(count(
                    connection,
                    "question WHERE visibility = 'PUBLIC_CATALOG'"
            )).isEqualTo(8);
            assertThat(count(
                    connection,
                    "question WHERE visibility = 'RESTRICTED'"
            )).isEqualTo(3);
            assertThat(count(
                    connection,
                    "question WHERE id = " + legacyGlobalId
                            + " AND visibility = 'RESTRICTED' AND course_id IS NULL"
            )).isEqualTo(1);
            assertThat(count(
                    connection,
                    "question WHERE id = " + courseQuestionId
                            + " AND visibility = 'RESTRICTED'"
            )).isEqualTo(1);
            assertThat(count(
                    connection,
                    "question WHERE id = " + aiVariantId
                            + " AND visibility = 'RESTRICTED' AND generated_by_ai = TRUE"
            )).isEqualTo(1);

            boolean rejected = false;
            try (PreparedStatement statement = connection.prepareStatement("""
                    UPDATE question
                    SET created_by = ?
                    WHERE external_key = 'fractions-denominator-addition'
                    """)) {
                statement.setLong(1, teacherId);
                statement.executeUpdate();
            } catch (SQLException exception) {
                rejected = true;
            }
            assertThat(rejected).isTrue();
            assertThat(count(
                    connection,
                    "question WHERE external_key = 'fractions-denominator-addition'"
                            + " AND visibility = 'PUBLIC_CATALOG' AND created_by IS NULL"
            )).isEqualTo(1);
        }
    }

    private long jdbcTemplateReturningCourse(Connection connection, long teacherId)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO course (name, exam, created_by)
                VALUES ('Visibility Course', 'VISIBILITY_EXAM', ?)
                RETURNING id
                """)) {
            statement.setLong(1, teacherId);
            try (ResultSet resultSet = statement.executeQuery()) {
                assertThat(resultSet.next()).isTrue();
                return resultSet.getLong(1);
            }
        }
    }

    private long insertQuestionBeforeVisibility(
            Connection connection,
            String externalKey,
            long teacherId,
            Long courseId,
            Long targetStudentId,
            boolean generatedByAi
    ) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO question (
                    external_key, exam, topic, subtopic, difficulty, prompt,
                    answer_type, correct_answer, explanation,
                    primary_misconception_key, active, created_by, course_id,
                    parent_question_id, target_student_id, generated_by_ai
                ) VALUES (?, 'VISIBILITY_EXAM', 'Topic', 'Subtopic', 'EASY',
                          'Visibility test prompt', 'EXACT', 'answer',
                          'Visibility test explanation', 'general.unclassified_error',
                          TRUE, ?, ?, NULL, ?, ?)
                RETURNING id
                """)) {
            statement.setString(1, externalKey);
            statement.setLong(2, teacherId);
            statement.setObject(3, courseId);
            statement.setObject(4, targetStudentId);
            statement.setBoolean(5, generatedByAi);
            try (ResultSet resultSet = statement.executeQuery()) {
                assertThat(resultSet.next()).isTrue();
                return resultSet.getLong(1);
            }
        }
    }

    @Test
    void demoStudentsAndTeacherAreSeededWithSyntheticUsernames() throws Exception {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT username, display_name, role FROM app_user "
                             + "WHERE role = 'STUDENT' ORDER BY username");
             ResultSet resultSet = statement.executeQuery()) {
            List<String> usernames = new ArrayList<>();
            while (resultSet.next()) {
                usernames.add(resultSet.getString("username"));
                assertThat(resultSet.getString("display_name")).isNotBlank();
            }
            assertThat(usernames).containsExactly("demo_student_1", "demo_student_2");
        }

        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT display_name, role FROM app_user WHERE username = ?")) {
            statement.setString(1, "demo_teacher");
            try (ResultSet resultSet = statement.executeQuery()) {
                assertThat(resultSet.next()).isTrue();
                assertThat(resultSet.getString("display_name")).isEqualTo("Demo Teacher");
                assertThat(resultSet.getString("role")).isEqualTo("TEACHER");
                assertThat(resultSet.next()).isFalse();
            }
        }
    }

    @Test
    void fractionsDenominatorQuestionIsSeededAndLinked() throws Exception {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT correct_answer, explanation, primary_misconception_key
                     FROM question
                     WHERE external_key = ?
                     """)) {
            statement.setString(1, "fractions-denominator-addition");
            try (ResultSet resultSet = statement.executeQuery()) {
                assertThat(resultSet.next()).isTrue();
                assertThat(resultSet.getString("correct_answer")).isEqualTo("5/6");
                assertThat(resultSet.getString("explanation")).contains("common denominator of 6");
                assertThat(resultSet.getString("primary_misconception_key"))
                        .isEqualTo("arithmetic.denominator_addition");
            }
        }

        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT qm.misconception_key
                     FROM question_misconception qm
                     JOIN question q ON q.id = qm.question_id
                     WHERE q.external_key = ?
                     ORDER BY qm.misconception_key
                     """);
             ResultSet resultSet = execute(statement, "fractions-denominator-addition")) {
            List<String> keys = new ArrayList<>();
            while (resultSet.next()) {
                keys.add(resultSet.getString(1));
            }
            assertThat(keys).containsExactly(
                    "arithmetic.common_denominator_error",
                    "arithmetic.denominator_addition"
            );
        }
    }

    @Test
    void everyCuratedQuestionHasAnswerExplanationAndCatalogReference() throws Exception {
        try (Connection connection = connection()) {
            assertThat(count(connection, "question WHERE active = FALSE")).isZero();

            try (PreparedStatement statement = connection.prepareStatement("""
                    SELECT q.external_key, q.correct_answer, q.explanation, q.answer_type,
                           q.primary_misconception_key, q.visibility, mc.key
                    FROM question q
                    LEFT JOIN misconception_catalog mc
                      ON mc.key = q.primary_misconception_key
                    ORDER BY q.external_key
                    """);
                 ResultSet resultSet = statement.executeQuery()) {
                int rows = 0;
                while (resultSet.next()) {
                    rows++;
                    assertThat(resultSet.getString("correct_answer")).isNotBlank();
                    assertThat(resultSet.getString("explanation")).isNotBlank();
                    assertThat(resultSet.getString("answer_type")).isEqualTo("EXACT");
                    assertThat(resultSet.getString("primary_misconception_key")).isNotBlank();
                    assertThat(resultSet.getString("visibility")).isEqualTo("PUBLIC_CATALOG");
                    assertThat(resultSet.getString("key")).isNotNull();
                }
                assertThat(rows).isEqualTo(8);
            }
        }
    }

    private long insertAttempt(
            Connection connection,
            long studentId,
            long questionId,
            boolean correct,
            String idempotencyKey,
            java.time.OffsetDateTime submittedAt
    ) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO attempt (
                    student_id, question_id, submitted_answer, reasoning,
                    confidence, time_taken_seconds, correct, submitted_at,
                    idempotency_key
                ) VALUES (?, ?, 'answer', 'legacy reasoning', 3, 10, ?, ?, ?)
                RETURNING id
                """)) {
            statement.setLong(1, studentId);
            statement.setLong(2, questionId);
            statement.setBoolean(3, correct);
            statement.setObject(4, submittedAt);
            statement.setString(5, idempotencyKey);
            try (ResultSet resultSet = statement.executeQuery()) {
                assertThat(resultSet.next()).isTrue();
                return resultSet.getLong(1);
            }
        }
    }

    private Connection connection() throws SQLException {
        return DriverManager.getConnection(
                POSTGRES.getJdbcUrl(),
                POSTGRES.getUsername(),
                POSTGRES.getPassword()
        );
    }

    private long count(Connection connection, String tableOrCondition) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT COUNT(*) FROM " + tableOrCondition);
             ResultSet resultSet = statement.executeQuery()) {
            resultSet.next();
            return resultSet.getLong(1);
        }
    }

    private ResultSet execute(PreparedStatement statement, String value) throws SQLException {
        statement.setString(1, value);
        return statement.executeQuery();
    }
}
