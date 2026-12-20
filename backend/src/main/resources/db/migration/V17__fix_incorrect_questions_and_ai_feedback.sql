-- Fix an incorrect seeded course question whose stored correct answer did not
-- match its explanation or the options, and normalise the quadratic topic.
UPDATE question
SET correct_answer = '2, 3',
    explanation = 'Factor x^2 - 5x + 6 = (x - 2)(x - 3). Setting each factor to zero gives x = 2 and x = 3.'
WHERE prompt LIKE '%x^2 - 5x + 6 = 0%'
  AND correct_answer = '1, 6';

UPDATE question
SET topic = 'Quadratic Equations'
WHERE lower(topic) IN ('quardratic equation', 'quadratic equation');

-- Migrate any legacy unclassified fallback on quadratic questions to a concrete
-- topic weakness so students see the topic they could not solve.
INSERT INTO misconception_catalog (key, label, description, exam_scope)
SELECT
    'ai.topic.quadratic_equations',
    'Quadratic Equations',
    'Unable to solve quadratic equations.',
    NULL
WHERE EXISTS (
    SELECT 1
    FROM question
    WHERE primary_misconception_key = 'general.unclassified_error'
      AND lower(topic) LIKE '%quadratic%'
)
ON CONFLICT (key) DO NOTHING;

UPDATE question
SET primary_misconception_key = 'ai.topic.quadratic_equations'
WHERE primary_misconception_key = 'general.unclassified_error'
  AND lower(topic) LIKE '%quadratic%';

INSERT INTO question_misconception (question_id, misconception_key)
SELECT id, 'ai.topic.quadratic_equations'
FROM question
WHERE primary_misconception_key = 'ai.topic.quadratic_equations'
ON CONFLICT (question_id, misconception_key) DO NOTHING;

-- Store Gemini's evaluation of a student's mistake and its verified solution
-- alongside the attempt so the feedback is available on reload.
ALTER TABLE attempt
    ADD COLUMN ai_feedback TEXT,
    ADD COLUMN ai_solution TEXT;
