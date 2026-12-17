package com.mistakemap.attempt;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MasteryEventRepository extends JpaRepository<MasteryEvent, Long> {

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
}
