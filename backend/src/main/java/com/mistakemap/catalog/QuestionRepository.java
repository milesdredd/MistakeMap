package com.mistakemap.catalog;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface QuestionRepository extends JpaRepository<Question, Long> {

    Optional<Question> findByExternalKey(String externalKey);

    List<Question> findAllByOrderByIdDesc();

    List<Question> findAllByCreatedByOrderByIdDesc(Long createdBy);

    @Query("""
            SELECT q
            FROM Question q
            WHERE q.active = true
              AND (
                  (q.visibility = com.mistakemap.catalog.QuestionVisibility.PUBLIC_CATALOG
                   AND q.courseId IS NULL
                   AND q.targetStudentId IS NULL)
                  OR (q.visibility = com.mistakemap.catalog.QuestionVisibility.RESTRICTED
                      AND q.courseId = :courseId)
              )
              AND (q.targetStudentId IS NULL OR q.targetStudentId = :studentId)
              AND LOWER(q.exam) = LOWER(:exam)
              AND LOWER(q.topic) = LOWER(:topic)
            ORDER BY q.id ASC
            """)
    List<Question> findEligibleForStudentByExamAndTopic(
            @Param("studentId") Long studentId,
            @Param("courseId") Long courseId,
            @Param("exam") String exam,
            @Param("topic") String topic,
            Pageable pageable
    );

    @Query("""
            SELECT q
            FROM Question q
            WHERE q.active = true
              AND (
                  (q.visibility = com.mistakemap.catalog.QuestionVisibility.PUBLIC_CATALOG
                   AND q.courseId IS NULL
                   AND q.targetStudentId IS NULL)
                  OR (q.visibility = com.mistakemap.catalog.QuestionVisibility.RESTRICTED
                      AND q.courseId = :courseId)
              )
              AND (q.targetStudentId IS NULL OR q.targetStudentId = :studentId)
              AND LOWER(q.exam) = LOWER(:exam)
            ORDER BY q.id ASC
            """)
    List<Question> findEligibleForStudentByExam(
            @Param("studentId") Long studentId,
            @Param("courseId") Long courseId,
            @Param("exam") String exam,
            Pageable pageable
    );

    @Query("""
            SELECT q
            FROM Question q
            WHERE q.active = true
              AND (
                  (q.visibility = com.mistakemap.catalog.QuestionVisibility.PUBLIC_CATALOG
                   AND q.courseId IS NULL
                   AND q.targetStudentId IS NULL)
                  OR (q.visibility = com.mistakemap.catalog.QuestionVisibility.RESTRICTED
                      AND q.courseId = :courseId)
              )
              AND (q.targetStudentId IS NULL OR q.targetStudentId = :studentId)
              AND LOWER(q.topic) = LOWER(:topic)
            ORDER BY q.id ASC
            """)
    List<Question> findEligibleForStudentByTopic(
            @Param("studentId") Long studentId,
            @Param("courseId") Long courseId,
            @Param("topic") String topic,
            Pageable pageable
    );

    @Query("""
            SELECT q
            FROM Question q
            WHERE q.active = true
              AND (
                  (q.visibility = com.mistakemap.catalog.QuestionVisibility.PUBLIC_CATALOG
                   AND q.courseId IS NULL
                   AND q.targetStudentId IS NULL)
                  OR (q.visibility = com.mistakemap.catalog.QuestionVisibility.RESTRICTED
                      AND q.courseId = :courseId)
              )
              AND (q.targetStudentId IS NULL OR q.targetStudentId = :studentId)
            ORDER BY q.id ASC
            """)
    List<Question> findEligibleForStudent(
            @Param("studentId") Long studentId,
            @Param("courseId") Long courseId,
            Pageable pageable
    );

    @Query("""
            SELECT q
            FROM Question q
            WHERE q.active = true
              AND q.visibility = com.mistakemap.catalog.QuestionVisibility.RESTRICTED
              AND q.courseId = :courseId
            ORDER BY q.id ASC
            """)
    List<Question> findActiveForCourse(@Param("courseId") Long courseId);

    @Query("""
            SELECT q
            FROM Question q
            WHERE q.active = true
              AND q.visibility = com.mistakemap.catalog.QuestionVisibility.RESTRICTED
              AND q.courseId = :courseId
              AND (q.targetStudentId IS NULL OR q.targetStudentId = :studentId)
            ORDER BY q.id ASC
            """)
    List<Question> findActiveForCourseForStudent(
            @Param("courseId") Long courseId,
            @Param("studentId") Long studentId
    );

    long countByActiveTrue();

    @Query("""
            SELECT q
            FROM Question q
            WHERE q.active = true
              AND q.visibility = com.mistakemap.catalog.QuestionVisibility.PUBLIC_CATALOG
              AND q.createdBy IS NULL
              AND q.courseId IS NULL
              AND q.targetStudentId IS NULL
              AND q.parentQuestionId IS NULL
              AND q.generatedByAi = false
            ORDER BY q.id ASC
            """)
    List<Question> findPublicCatalogForAdaptive();

    @Query("""
            SELECT q
            FROM Question q
            WHERE q.active = true
              AND (
                  (q.visibility = com.mistakemap.catalog.QuestionVisibility.PUBLIC_CATALOG
                   AND q.courseId IS NULL
                   AND q.targetStudentId IS NULL)
                  OR (q.visibility = com.mistakemap.catalog.QuestionVisibility.RESTRICTED
                      AND q.courseId = :courseId)
              )
              AND (q.targetStudentId IS NULL OR q.targetStudentId = :studentId)
            ORDER BY q.id ASC
            """)
    List<Question> findVisibleForAdaptive(
            @Param("studentId") Long studentId,
            @Param("courseId") Long courseId
    );

    @Query("""
            SELECT q
            FROM Question q
            WHERE q.active = true
              AND (
                  (q.visibility = com.mistakemap.catalog.QuestionVisibility.PUBLIC_CATALOG
                   AND q.courseId IS NULL
                   AND q.targetStudentId IS NULL)
                  OR (q.visibility = com.mistakemap.catalog.QuestionVisibility.RESTRICTED
                      AND q.courseId = :courseId)
              )
              AND (q.targetStudentId IS NULL OR q.targetStudentId = :studentId)
              AND LOWER(q.exam) = LOWER(:exam)
            ORDER BY q.id ASC
            """)
    List<Question> findVisibleForAdaptiveByExam(
            @Param("studentId") Long studentId,
            @Param("courseId") Long courseId,
            @Param("exam") String exam
    );

    @Query("""
            SELECT q
            FROM Question q
            WHERE q.active = true
              AND (
                  (q.visibility = com.mistakemap.catalog.QuestionVisibility.PUBLIC_CATALOG
                   AND q.courseId IS NULL
                   AND q.targetStudentId IS NULL)
                  OR (q.visibility = com.mistakemap.catalog.QuestionVisibility.RESTRICTED
                      AND q.courseId = :courseId)
              )
              AND (q.targetStudentId IS NULL OR q.targetStudentId = :studentId)
              AND LOWER(q.topic) = LOWER(:topic)
            ORDER BY q.id ASC
            """)
    List<Question> findVisibleForAdaptiveByTopic(
            @Param("studentId") Long studentId,
            @Param("courseId") Long courseId,
            @Param("topic") String topic
    );

    @Query("""
            SELECT q
            FROM Question q
            WHERE q.active = true
              AND (
                  (q.visibility = com.mistakemap.catalog.QuestionVisibility.PUBLIC_CATALOG
                   AND q.courseId IS NULL
                   AND q.targetStudentId IS NULL)
                  OR (q.visibility = com.mistakemap.catalog.QuestionVisibility.RESTRICTED
                      AND q.courseId = :courseId)
              )
              AND (q.targetStudentId IS NULL OR q.targetStudentId = :studentId)
              AND LOWER(q.exam) = LOWER(:exam)
              AND LOWER(q.topic) = LOWER(:topic)
            ORDER BY q.id ASC
            """)
    List<Question> findVisibleForAdaptiveByExamAndTopic(
            @Param("studentId") Long studentId,
            @Param("courseId") Long courseId,
            @Param("exam") String exam,
            @Param("topic") String topic
    );

    @Query("""
            SELECT mc.key
            FROM Question q
            JOIN q.targetMisconceptions mc
            WHERE q.id = :questionId
            ORDER BY mc.key ASC
            """)
    List<String> findTargetMisconceptionKeys(@Param("questionId") Long questionId);
}
