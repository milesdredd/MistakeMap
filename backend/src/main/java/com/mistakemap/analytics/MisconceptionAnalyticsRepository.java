package com.mistakemap.analytics;

import com.mistakemap.attempt.StudentMisconception;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface MisconceptionAnalyticsRepository
        extends Repository<StudentMisconception, Long> {

    @Query(value = """
            SELECT sm.confirmed_misconception_key AS "misconceptionKey",
                   mc.label AS "label",
                   q.topic AS "topic",
                   q.exam AS "exam",
                   COUNT(DISTINCT a.student_id) AS "affectedStudentCount",
                   COUNT(sm.id) AS "confirmedRecordCount"
            FROM student_misconception sm
            JOIN attempt a ON a.id = sm.attempt_id
            JOIN question q ON q.id = a.question_id
            JOIN misconception_catalog mc
              ON mc.key = sm.confirmed_misconception_key
            JOIN app_user s ON s.id = a.student_id
            JOIN course c ON c.id = s.course_id
            WHERE sm.confirmation_state = 'CONFIRMED'
              AND c.created_by = :teacherId
              AND (q.visibility = 'PUBLIC_CATALOG'
                   OR (q.visibility = 'RESTRICTED'
                       AND q.course_id = c.id
                       AND (q.target_student_id IS NULL
                            OR q.target_student_id = a.student_id)))
              AND (CAST(:topic AS TEXT) = ''
                   OR LOWER(q.topic) = LOWER(CAST(:topic AS TEXT)))
              AND (CAST(:exam AS TEXT) = ''
                   OR LOWER(q.exam) = LOWER(CAST(:exam AS TEXT)))
            GROUP BY sm.confirmed_misconception_key, mc.label, q.topic, q.exam
            ORDER BY COUNT(DISTINCT a.student_id) DESC,
                     COUNT(sm.id) DESC,
                     sm.confirmed_misconception_key ASC,
                     q.topic ASC,
                     q.exam ASC
            """, nativeQuery = true)
    List<MisconceptionAggregateProjection> aggregateConfirmedMisconceptions(
            @Param("teacherId") Long teacherId,
            @Param("topic") String topic,
            @Param("exam") String exam
    );

    @Query(value = """
            SELECT COUNT(DISTINCT a.student_id)
            FROM student_misconception sm
            JOIN attempt a ON a.id = sm.attempt_id
            JOIN question q ON q.id = a.question_id
            JOIN app_user s ON s.id = a.student_id
            JOIN course c ON c.id = s.course_id
            WHERE sm.confirmation_state = 'CONFIRMED'
              AND c.created_by = :teacherId
              AND (q.visibility = 'PUBLIC_CATALOG'
                   OR (q.visibility = 'RESTRICTED'
                       AND q.course_id = c.id
                       AND (q.target_student_id IS NULL
                            OR q.target_student_id = a.student_id)))
              AND (CAST(:topic AS TEXT) = ''
                   OR LOWER(q.topic) = LOWER(CAST(:topic AS TEXT)))
              AND (CAST(:exam AS TEXT) = ''
                   OR LOWER(q.exam) = LOWER(CAST(:exam AS TEXT)))
            """, nativeQuery = true)
    long countDistinctAffectedStudents(
            @Param("teacherId") Long teacherId,
            @Param("topic") String topic,
            @Param("exam") String exam
    );
}
