package com.mistakemap.geniffy;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GeniffyMemorySyncRepository
        extends JpaRepository<GeniffyMemorySync, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT s
            FROM GeniffyMemorySync s
            WHERE s.misconceptionId = :misconceptionId
            """)
    Optional<GeniffyMemorySync> findByIdForUpdate(
            @Param("misconceptionId") Long misconceptionId
    );

    @Query("""
            SELECT s.misconceptionId
            FROM GeniffyMemorySync s
            WHERE s.status = :status
              AND s.attemptCount < :maxAttempts
            ORDER BY s.updatedAt ASC, s.misconceptionId ASC
            """)
    List<Long> findRetryableIds(
            @Param("status") GeniffyMemorySyncStatus status,
            @Param("maxAttempts") int maxAttempts,
            Pageable pageable
    );
}
