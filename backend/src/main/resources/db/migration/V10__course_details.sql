ALTER TABLE course
    ADD COLUMN duration VARCHAR(120),
    ADD COLUMN class_timing VARCHAR(200),
    ADD COLUMN exam_details TEXT,
    ADD COLUMN details_markdown TEXT;
