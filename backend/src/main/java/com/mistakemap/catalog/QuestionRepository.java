package com.mistakemap.catalog;

import java.util.Optional;
import java.util.List;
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
              AND q.student_only = false
              AND (q.targetStudentId IS NULL OR q.targetStudentId = :studentId)
              AND (q.courseId IS NULL OR q.courseId = :courseId)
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
              AND q.student_only = false
              AND (q.targetStudentId IS NULL OR q.targetStudentId = :studentId)
              AND (q.courseId IS NULL OR q.courseId = :courseId)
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
              AND q.student_only = false
              AND (q.targetStudentId IS NULL OR q.targetStudentId = :studentId)
              AND (q.courseId IS NULL OR q.courseId = :courseId)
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
              AND q.student_only = false
              AND (q.targetStudentId IS NULL OR q.targetStudentId = :studentId)
              AND (q.courseId IS NULL OR q.courseId = :courseId)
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
              AND q.student_only = false
              AND q.courseId = :courseId
            ORDER BY q.id ASC
            """)
    List<Question> findActiveForCourse(@Param("courseId") Long courseId);

    @Query("""
            SELECT q
            FROM Question q
            WHERE q.active = true
              AND q.student_only = false
              AND q.courseId = :courseId
              AND (q.targetStudentId IS NULL OR q.targetStudentId = :studentId)
            ORDER BY q.id ASC
            """)
    List<Question> findActiveForCourseForStudent(
            @Param("courseId") Long courseId,
            @Param("studentId") Long studentId
    );

    long countByActiveTrue();

    @Query("SELECT q FROM Question q WHERE q.active = true AND q.student_only = false ORDER BY q.id ASC")
    List<Question> findActiveForAdaptive();

    @Query("""
            SELECT q
            FROM Question q
            WHERE q.active = true AND q.student_only = false AND LOWER(q.exam) = LOWER(:exam)
            ORDER BY q.id ASC
            """)
    List<Question> findActiveForAdaptiveByExam(@Param("exam") String exam);

    @Query("""
            SELECT q
            FROM Question q
            WHERE q.active = true AND q.student_only = false AND LOWER(q.topic) = LOWER(:topic)
            ORDER BY q.id ASC
            """)
    List<Question> findActiveForAdaptiveByTopic(@Param("topic") String topic);

    @Query("""
            SELECT q
            FROM Question q
            WHERE q.active = true
              AND q.student_only = false
              AND LOWER(q.exam) = LOWER(:exam)
              AND LOWER(q.topic) = LOWER(:topic)
            ORDER BY q.id ASC
            """)
    List<Question> findActiveForAdaptiveByExamAndTopic(
            @Param("exam") String exam,
            @Param("topic") String topic
    );

    List<Question> findByActiveTrueOrderByIdAsc(Pageable pageable);

    List<Question> findByActiveTrueAndExamIgnoreCaseOrderByIdAsc(String exam, Pageable pageable);

    List<Question> findByActiveTrueAndTopicIgnoreCaseOrderByIdAsc(String topic, Pageable pageable);

    List<Question> findByActiveTrueAndExamIgnoreCaseAndTopicIgnoreCaseOrderByIdAsc(
            String exam,
            String topic,
            Pageable pageable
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
