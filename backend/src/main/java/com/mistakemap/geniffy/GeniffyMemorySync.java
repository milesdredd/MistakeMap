package com.mistakemap.geniffy;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "geniffy_memory_sync")
public class GeniffyMemorySync {

    @Id
    @Column(name = "misconception_id", nullable = false)
    private Long misconceptionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private GeniffyMemorySyncStatus status;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "last_attempt_at")
    private Instant lastAttemptAt;

    @Column(name = "last_success_at")
    private Instant lastSuccessAt;

    @Column(name = "last_error_code", length = 40)
    private String lastErrorCode;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected GeniffyMemorySync() {
    }

    public GeniffyMemorySync(Long misconceptionId, Instant createdAt) {
        this.misconceptionId = misconceptionId;
        this.status = GeniffyMemorySyncStatus.PENDING;
        this.attemptCount = 0;
        this.createdAt = createdAt;
        this.updatedAt = createdAt;
    }

    public void recordAttemptStarted(Instant now) {
        this.attemptCount += 1;
        this.lastAttemptAt = now;
        this.updatedAt = now;
    }

    public void reopenForRewrite(Instant now) {
        this.status = GeniffyMemorySyncStatus.PENDING;
        this.attemptCount = 0;
        this.lastErrorCode = null;
        this.updatedAt = now;
    }

    public void recordSuccess(Instant now) {
        this.status = GeniffyMemorySyncStatus.SYNCED;
        this.lastSuccessAt = now;
        this.lastErrorCode = null;
        this.updatedAt = now;
    }

    public void recordFailure(Instant now, String errorCode, int maxAttempts) {
        this.lastErrorCode = errorCode;
        this.updatedAt = now;
        this.status = attemptCount >= maxAttempts
                ? GeniffyMemorySyncStatus.FAILED
                : GeniffyMemorySyncStatus.PENDING;
    }

    public void markInvalidLocalState(Instant now, String errorCode) {
        this.status = GeniffyMemorySyncStatus.FAILED;
        this.lastErrorCode = errorCode;
        this.updatedAt = now;
    }

    public Long getMisconceptionId() {
        return misconceptionId;
    }

    public GeniffyMemorySyncStatus getStatus() {
        return status;
    }

    public int getAttemptCount() {
        return attemptCount;
    }

    public Instant getLastAttemptAt() {
        return lastAttemptAt;
    }

    public Instant getLastSuccessAt() {
        return lastSuccessAt;
    }

    public String getLastErrorCode() {
        return lastErrorCode;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
