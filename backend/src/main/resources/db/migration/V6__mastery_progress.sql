ALTER TABLE mastery_event
    DROP CONSTRAINT mastery_event_event_type_check;

ALTER TABLE mastery_event
    ADD CONSTRAINT mastery_event_event_type_check
    CHECK (event_type IN ('CONFIRMED', 'MASTERED'));

ALTER TABLE mastery_event
    DROP CONSTRAINT mastery_event_attempt_id_key;

CREATE UNIQUE INDEX uq_mastery_event_confirmed_attempt
    ON mastery_event (attempt_id)
    WHERE event_type = 'CONFIRMED';

CREATE UNIQUE INDEX uq_mastery_event_mastered_student_misconception
    ON mastery_event (student_id, misconception_key)
    WHERE event_type = 'MASTERED';

WITH confirmed_misconceptions AS (
    SELECT
        confirmation_attempt.student_id,
        sm.confirmed_misconception_key AS misconception_key,
        MIN(sm.confirmed_at) AS confirmed_at
    FROM student_misconception sm
    JOIN attempt confirmation_attempt
      ON confirmation_attempt.id = sm.attempt_id
    WHERE sm.confirmation_state = 'CONFIRMED'
      AND sm.confirmed_misconception_key IS NOT NULL
      AND sm.confirmed_at IS NOT NULL
    GROUP BY confirmation_attempt.student_id, sm.confirmed_misconception_key
),
qualifying AS (
    SELECT DISTINCT
        cm.student_id,
        a.id AS attempt_id,
        cm.misconception_key,
        a.submitted_at
    FROM confirmed_misconceptions cm
    JOIN attempt a
      ON a.student_id = cm.student_id
    JOIN question_misconception qm
      ON qm.question_id = a.question_id
     AND qm.misconception_key = cm.misconception_key
    WHERE a.correct = TRUE
      AND a.submitted_at > cm.confirmed_at
),
ranked AS (
    SELECT
        student_id,
        attempt_id,
        misconception_key,
        submitted_at,
        ROW_NUMBER() OVER (
            PARTITION BY student_id, misconception_key
            ORDER BY submitted_at ASC, attempt_id ASC
        ) AS qualifying_rank
    FROM qualifying
)
INSERT INTO mastery_event (
    student_id,
    attempt_id,
    misconception_key,
    event_type,
    created_at
)
SELECT
    student_id,
    attempt_id,
    misconception_key,
    'MASTERED',
    submitted_at
FROM ranked
WHERE qualifying_rank = 2;
