ALTER TABLE question
    ADD COLUMN parent_question_id BIGINT REFERENCES question(id),
    ADD COLUMN target_student_id BIGINT REFERENCES app_user(id),
    ADD COLUMN generated_by_ai BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN ai_rationale TEXT;

CREATE INDEX idx_question_course_target
    ON question (course_id, target_student_id);
