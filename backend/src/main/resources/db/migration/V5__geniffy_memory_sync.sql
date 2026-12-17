CREATE TABLE geniffy_memory_sync (
    misconception_id BIGINT PRIMARY KEY
        REFERENCES student_misconception(id) ON DELETE CASCADE,
    status VARCHAR(20) NOT NULL
        CHECK (status IN ('PENDING', 'SYNCED', 'FAILED')),
    attempt_count INTEGER NOT NULL DEFAULT 0
        CHECK (attempt_count >= 0),
    last_attempt_at TIMESTAMPTZ,
    last_success_at TIMESTAMPTZ,
    last_error_code VARCHAR(40),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_geniffy_memory_sync_status
    ON geniffy_memory_sync (status, updated_at);

INSERT INTO geniffy_memory_sync (
    misconception_id,
    status,
    attempt_count,
    created_at,
    updated_at
)
SELECT
    id,
    'PENDING',
    0,
    COALESCE(confirmed_at, CURRENT_TIMESTAMP),
    COALESCE(confirmed_at, CURRENT_TIMESTAMP)
FROM student_misconception
WHERE confirmation_state = 'CONFIRMED';
