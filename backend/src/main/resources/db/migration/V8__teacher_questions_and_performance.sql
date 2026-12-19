ALTER TABLE question
    ADD COLUMN created_by BIGINT REFERENCES app_user(id);

CREATE INDEX idx_question_created_by ON question (created_by);

-- Fallback catalog entry so teacher-authored questions always have a
-- misconception to propose when a student answers incorrectly.
INSERT INTO misconception_catalog (key, label, description, exam_scope) VALUES
(
    'general.unclassified_error',
    'Unclassified error',
    'An incorrect answer without a more specific catalogued misconception.',
    NULL
)
ON CONFLICT (key) DO NOTHING;
