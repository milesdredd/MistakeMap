CREATE TABLE misconception_catalog (
    key VARCHAR(100) PRIMARY KEY,
    label VARCHAR(160) NOT NULL,
    description TEXT NOT NULL,
    exam_scope VARCHAR(20)
);

CREATE TABLE question (
    id BIGSERIAL PRIMARY KEY,
    external_key VARCHAR(100) NOT NULL UNIQUE,
    exam VARCHAR(40) NOT NULL,
    topic VARCHAR(80) NOT NULL,
    subtopic VARCHAR(80) NOT NULL,
    difficulty VARCHAR(20) NOT NULL,
    prompt TEXT NOT NULL,
    answer_type VARCHAR(20) NOT NULL,
    correct_answer TEXT NOT NULL,
    explanation TEXT NOT NULL,
    primary_misconception_key VARCHAR(100) NOT NULL REFERENCES misconception_catalog(key),
    active BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE question_misconception (
    question_id BIGINT NOT NULL REFERENCES question(id) ON DELETE CASCADE,
    misconception_key VARCHAR(100) NOT NULL REFERENCES misconception_catalog(key),
    PRIMARY KEY (question_id, misconception_key)
);

CREATE INDEX idx_question_exam_topic ON question (exam, topic);
CREATE INDEX idx_question_primary_misconception ON question (primary_misconception_key);
