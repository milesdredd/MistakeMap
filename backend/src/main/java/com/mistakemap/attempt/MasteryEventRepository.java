package com.mistakemap.attempt;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MasteryEventRepository extends JpaRepository<MasteryEvent, Long> {

    @Modifying
    @Query("""
            DELETE FROM MasteryEvent me
            WHERE me.attempt.id = :attemptId
              AND me.misconceptionKey = :misconceptionKey
              AND me.eventType = :eventType
            """)
    int deleteByAttemptAndMisconceptionKeyAndEventType(
            @Param("attemptId") Long attemptId,
            @Param("misconceptionKey") String misconceptionKey,
            @Param("eventType") String eventType
    );

    @Query("""
            SELECT me
            FROM MasteryEvent me
            WHERE me.student.id = :studentId
              AND me.misconceptionKey = :misconceptionKey
              AND me.eventType = :eventType
            ORDER BY me.id ASC
            """)
    List<MasteryEvent> findByStudentAndMisconceptionAndType(
            @Param("studentId") Long studentId,
            @Param("misconceptionKey") String misconceptionKey,
            @Param("eventType") String eventType
    );

    @Query("""
            SELECT me
            FROM MasteryEvent me
            JOIN me.attempt a
            JOIN a.question q
            WHERE me.student.id = :studentId
              AND me.misconceptionKey = :misconceptionKey
              AND me.eventType = :eventType
              AND (
                  (q.visibility = com.mistakemap.catalog.QuestionVisibility.PUBLIC_CATALOG
                   AND q.createdBy IS NULL
                   AND q.courseId IS NULL
                   AND q.targetStudentId IS NULL
                   AND q.parentQuestionId IS NULL
                   AND q.generatedByAi = false)
                  OR (q.visibility = com.mistakemap.catalog.QuestionVisibility.RESTRICTED
                      AND q.courseId IN (
                          SELECT c.id
                          FROM Course c
                          WHERE c.createdBy = :teacherId
                      )
                      AND (q.targetStudentId IS NULL
                           OR q.targetStudentId = a.student.id))
              )
            ORDER BY me.id ASC
            """)
    List<MasteryEvent> findVisibleToTeacherByStudentAndMisconceptionAndType(
            @Param("studentId") Long studentId,
            @Param("misconceptionKey") String misconceptionKey,
            @Param("eventType") String eventType,
            @Param("teacherId") Long teacherId
    );
}
