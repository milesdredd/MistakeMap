CREATE TABLE app_user (
    id BIGSERIAL PRIMARY KEY,
    username VARCHAR(50) NOT NULL UNIQUE,
    display_name VARCHAR(120) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE attempt (
    id BIGSERIAL PRIMARY KEY,
    student_id BIGINT NOT NULL REFERENCES app_user(id),
    question_id BIGINT NOT NULL REFERENCES question(id),
    submitted_answer TEXT NOT NULL,
    reasoning TEXT NOT NULL,
    confidence INTEGER NOT NULL CHECK (confidence BETWEEN 1 AND 5),
    time_taken_seconds INTEGER NOT NULL CHECK (time_taken_seconds >= 0),
    correct BOOLEAN NOT NULL,
    submitted_at TIMESTAMPTZ NOT NULL,
    idempotency_key VARCHAR(100) NOT NULL,
    CONSTRAINT uq_attempt_student_idempotency UNIQUE (student_id, idempotency_key)
);

CREATE INDEX idx_attempt_student_submitted ON attempt (student_id, submitted_at DESC);
CREATE INDEX idx_attempt_question ON attempt (question_id);

CREATE TABLE student_misconception (
    id BIGSERIAL PRIMARY KEY,
    attempt_id BIGINT NOT NULL UNIQUE REFERENCES attempt(id) ON DELETE CASCADE,
    proposed_misconception_key VARCHAR(100) NOT NULL REFERENCES misconception_catalog(key),
    confirmed_misconception_key VARCHAR(100) REFERENCES misconception_catalog(key),
    confirmation_state VARCHAR(20) NOT NULL
        CHECK (confirmation_state IN ('PROPOSED', 'CONFIRMED')),
    proposed_at TIMESTAMPTZ NOT NULL,
    confirmed_at TIMESTAMPTZ,
    CONSTRAINT chk_student_misconception_confirmation CHECK (
        (confirmation_state = 'PROPOSED'
            AND confirmed_misconception_key IS NULL
            AND confirmed_at IS NULL)
        OR
        (confirmation_state = 'CONFIRMED'
            AND confirmed_misconception_key IS NOT NULL
            AND confirmed_at IS NOT NULL)
    )
);

CREATE INDEX idx_student_misconception_confirmed
    ON student_misconception (confirmed_misconception_key);

CREATE TABLE mastery_event (
    id BIGSERIAL PRIMARY KEY,
    student_id BIGINT NOT NULL REFERENCES app_user(id),
    attempt_id BIGINT NOT NULL UNIQUE REFERENCES attempt(id) ON DELETE CASCADE,
    misconception_key VARCHAR(100) NOT NULL REFERENCES misconception_catalog(key),
    event_type VARCHAR(20) NOT NULL CHECK (event_type IN ('CONFIRMED')),
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_mastery_event_student_misconception
    ON mastery_event (student_id, misconception_key);
