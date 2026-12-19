ALTER TABLE question
    ADD COLUMN course_id BIGINT REFERENCES course(id);

CREATE INDEX idx_question_course ON question (course_id);
