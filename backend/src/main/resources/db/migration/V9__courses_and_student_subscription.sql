CREATE TABLE course (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    description TEXT,
    exam VARCHAR(40) NOT NULL,
    created_by BIGINT NOT NULL REFERENCES app_user(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_course_exam ON course (exam);
CREATE INDEX idx_course_created_by ON course (created_by);

ALTER TABLE app_user
    ADD COLUMN course_id BIGINT REFERENCES course(id);

CREATE INDEX idx_app_user_course ON app_user (course_id);
