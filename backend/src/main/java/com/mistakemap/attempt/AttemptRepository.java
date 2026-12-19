package com.mistakemap.attempt;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AttemptRepository extends JpaRepository<Attempt, Long> {

    Optional<Attempt> findByStudentIdAndIdempotencyKey(Long studentId, String idempotencyKey);

    long countByStudentId(Long studentId);

    long countByStudentIdAndCorrectTrue(Long studentId);

    @Query("""
            SELECT AVG(a.confidence)
            FROM Attempt a
            WHERE a.student.id = :studentId
            """)
    Double findAverageConfidenceByStudentId(@Param("studentId") Long studentId);

    @Query("""
            SELECT AVG(a.timeTakenSeconds)
            FROM Attempt a
            WHERE a.student.id = :studentId
            """)
    Double findAverageTimeTakenSecondsByStudentId(@Param("studentId") Long studentId);

    @Query("""
            SELECT MAX(a.submittedAt)
            FROM Attempt a
            WHERE a.student.id = :studentId
            """)
    Instant findLastSubmittedAtByStudentId(@Param("studentId") Long studentId);

    @EntityGraph(attributePaths = {"question"})
    @Query("""
            SELECT a
            FROM Attempt a
            WHERE a.student.id = :studentId
            ORDER BY a.submittedAt DESC, a.id DESC
            """)
    List<Attempt> findRecentByStudentId(
            @Param("studentId") Long studentId,
            Pageable pageable
    );

    @Query("""
            SELECT DISTINCT a.question.id
            FROM Attempt a
            WHERE a.student.id = :studentId AND a.correct = true
            """)
    List<Long> findCorrectlyAnsweredQuestionIdsByStudentId(
            @Param("studentId") Long studentId
    );

    @Query(value = """
            SELECT DISTINCT a.id, a.submitted_at
            FROM attempt a
            JOIN question_misconception qm
              ON qm.question_id = a.question_id
            WHERE a.student_id = :studentId
              AND a.correct = TRUE
              AND a.submitted_at > :confirmedAt
              AND qm.misconception_key = :misconceptionKey
            ORDER BY a.submitted_at ASC, a.id ASC
            LIMIT :limit
            """, nativeQuery = true)
    List<Object[]> findQualifyingCorrectAttemptRefs(
            @Param("studentId") Long studentId,
            @Param("misconceptionKey") String misconceptionKey,
            @Param("confirmedAt") Instant confirmedAt,
            @Param("limit") int limit
    );

    @Query(value = """
            SELECT COUNT(DISTINCT a.id)
            FROM attempt a
            JOIN question_misconception qm
              ON qm.question_id = a.question_id
            WHERE a.student_id = :studentId
              AND a.correct = TRUE
              AND a.submitted_at > :confirmedAt
              AND qm.misconception_key = :misconceptionKey
            """, nativeQuery = true)
    long countQualifyingCorrectAttempts(
            @Param("studentId") Long studentId,
            @Param("misconceptionKey") String misconceptionKey,
            @Param("confirmedAt") Instant confirmedAt
    );
}
