package com.mistakemap.attempt;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StudentMisconceptionRepository
        extends JpaRepository<StudentMisconception, Long> {

    Optional<StudentMisconception> findByAttemptId(Long attemptId);

    @Query("""
            SELECT sm
            FROM StudentMisconception sm
            JOIN FETCH sm.attempt a
            JOIN FETCH a.question
            WHERE a.student.id = :studentId
              AND sm.confirmationState = :state
            ORDER BY sm.id ASC
            """)
    List<StudentMisconception> findConfirmedByStudentId(
            @Param("studentId") Long studentId,
            @Param("state") ConfirmationState state
    );

    @Query("""
            SELECT sm
            FROM StudentMisconception sm
            JOIN FETCH sm.attempt a
            JOIN FETCH a.student
            JOIN FETCH a.question
            WHERE sm.id = :id
            """)
    Optional<StudentMisconception> findDetailedById(@Param("id") Long id);

    @Query("""
            SELECT sm
            FROM StudentMisconception sm
            JOIN FETCH sm.attempt a
            JOIN FETCH a.student
            JOIN FETCH a.question
            WHERE a.student.id = :studentId
              AND sm.confirmationState = :state
              AND sm.confirmedMisconceptionKey IN :misconceptionKeys
            ORDER BY sm.id ASC
            """)
    List<StudentMisconception> findConfirmedByStudentAndKeys(
            @Param("studentId") Long studentId,
            @Param("state") ConfirmationState state,
            @Param("misconceptionKeys") Collection<String> misconceptionKeys
    );

    @Query("""
            SELECT MIN(sm.confirmedAt)
            FROM StudentMisconception sm
            JOIN sm.attempt a
            WHERE a.student.id = :studentId
              AND sm.confirmedMisconceptionKey = :misconceptionKey
              AND sm.confirmationState = :state
            """)
    Instant findEarliestConfirmedAt(
            @Param("studentId") Long studentId,
            @Param("misconceptionKey") String misconceptionKey,
            @Param("state") ConfirmationState state
    );
}
