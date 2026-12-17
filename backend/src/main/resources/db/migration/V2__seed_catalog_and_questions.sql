INSERT INTO misconception_catalog (key, label, description, exam_scope) VALUES
('arithmetic.denominator_addition', 'Denominator addition', 'Adds denominators directly when adding fractions.', 'FOUNDATION'),
('arithmetic.common_denominator_error', 'Common denominator error', 'Chooses or converts to an incorrect common denominator.', 'FOUNDATION'),
('algebra.necessary_vs_sufficient', 'Necessary versus sufficient', 'Treats a necessary condition as sufficient or ignores another solution.', 'JEE_ADVANCED'),
('combinatorics.permutation_vs_combination', 'Permutation versus combination', 'Counts ordered arrangements when only a selection is required, or vice versa.', 'JEE_ADVANCED'),
('combinatorics.double_counting', 'Double counting', 'Counts overlapping cases twice without subtracting the overlap.', 'JEE_ADVANCED'),
('probability.missing_case', 'Missing sample-space case', 'Omits one or more equally likely outcomes when counting a probability.', 'ISI_BSTAT'),
('geometry.angle_sum_error', 'Angle relationship error', 'Misuses triangle angle or side relationships.', 'JEE_ADVANCED'),
('logic.quantifier_error', 'Quantifier reasoning error', 'Draws a conclusion that the quantifiers do not support.', 'ISI_BSTAT');

INSERT INTO question (
    external_key,
    exam,
    topic,
    subtopic,
    difficulty,
    prompt,
    answer_type,
    correct_answer,
    explanation,
    primary_misconception_key,
    active
) VALUES
(
    'fractions-denominator-addition',
    'JEE_ADVANCED',
    'Arithmetic',
    'Fractions',
    'EASY',
    'What is 1/2 + 1/3? Give the answer as a fraction in lowest terms.',
    'EXACT',
    '5/6',
    'Use a common denominator of 6: 1/2 = 3/6 and 1/3 = 2/6, so the sum is 5/6.',
    'arithmetic.denominator_addition',
    TRUE
),
(
    'fractions-targeted-common-denominator',
    'JEE_ADVANCED',
    'Arithmetic',
    'Fractions',
    'EASY',
    'What is 1/4 + 1/6? Give the answer as a fraction in lowest terms.',
    'EXACT',
    '5/12',
    'Use a common denominator of 12: 1/4 = 3/12 and 1/6 = 2/12, so the sum is 5/12.',
    'arithmetic.denominator_addition',
    TRUE
),
(
    'algebra-implication-square',
    'JEE_ADVANCED',
    'Algebra',
    'Logic and Implications',
    'EASY',
    'For real x, is the statement x^2 = 4 implies x = 2 true or false? Answer TRUE or FALSE.',
    'EXACT',
    'FALSE',
    'x = -2 also satisfies x^2 = 4, so the implication is false.',
    'algebra.necessary_vs_sufficient',
    TRUE
),
(
    'combinatorics-committee-of-three',
    'ISI_BSTAT',
    'Combinatorics',
    'Counting',
    'EASY',
    'How many ways can a 3-member committee be chosen from 5 people? Answer with an integer.',
    'EXACT',
    '10',
    'Order does not matter, so use C(5,3) = 10.',
    'combinatorics.permutation_vs_combination',
    TRUE
),
(
    'probability-two-dice-sum-seven',
    'ISI_BSTAT',
    'Probability',
    'Sample Spaces',
    'MEDIUM',
    'Two fair six-sided dice are rolled. What is the probability that the sum is 7? Give a fraction in lowest terms.',
    'EXACT',
    '1/6',
    'There are 36 equally likely outcomes and 6 sum to 7, so the probability is 6/36 = 1/6.',
    'probability.missing_case',
    TRUE
),
(
    'logic-syllogism-quantifiers',
    'ISI_BSTAT',
    'Logic',
    'Quantifiers',
    'MEDIUM',
    'All A are B. Some B are C. Does it follow that some A are C? Answer YES, NO, or CANNOT_BE_DETERMINED.',
    'EXACT',
    'CANNOT_BE_DETERMINED',
    'The C items that are B may lie outside A, so no A need be C.',
    'logic.quantifier_error',
    TRUE
),
(
    'geometry-isosceles-angles',
    'JEE_ADVANCED',
    'Geometry',
    'Triangles',
    'EASY',
    'In triangle ABC, AB = AC and angle B = 70 degrees. What is angle A in degrees? Answer with an integer.',
    'EXACT',
    '40',
    'Equal sides give equal base angles B and C, so angle A = 180 - 70 - 70 = 40 degrees.',
    'geometry.angle_sum_error',
    TRUE
),
(
    'combinatorics-inclusion-exclusion-1-to-30',
    'JEE_ADVANCED',
    'Combinatorics',
    'Inclusion-Exclusion',
    'MEDIUM',
    'How many integers from 1 to 30 are divisible by 2 or 3? Answer with an integer.',
    'EXACT',
    '20',
    'There are 15 multiples of 2 and 10 multiples of 3; 5 multiples of 6 were counted twice, so the answer is 15 + 10 - 5 = 20.',
    'combinatorics.double_counting',
    TRUE
);

INSERT INTO question_misconception (question_id, misconception_key)
SELECT id, 'arithmetic.denominator_addition'
FROM question WHERE external_key = 'fractions-denominator-addition';

INSERT INTO question_misconception (question_id, misconception_key)
SELECT id, 'arithmetic.common_denominator_error'
FROM question WHERE external_key = 'fractions-denominator-addition';

INSERT INTO question_misconception (question_id, misconception_key)
SELECT id, 'arithmetic.denominator_addition'
FROM question WHERE external_key = 'fractions-targeted-common-denominator';

INSERT INTO question_misconception (question_id, misconception_key)
SELECT id, 'arithmetic.common_denominator_error'
FROM question WHERE external_key = 'fractions-targeted-common-denominator';

INSERT INTO question_misconception (question_id, misconception_key)
SELECT id, 'algebra.necessary_vs_sufficient'
FROM question WHERE external_key = 'algebra-implication-square';

INSERT INTO question_misconception (question_id, misconception_key)
SELECT id, 'combinatorics.permutation_vs_combination'
FROM question WHERE external_key = 'combinatorics-committee-of-three';

INSERT INTO question_misconception (question_id, misconception_key)
SELECT id, 'probability.missing_case'
FROM question WHERE external_key = 'probability-two-dice-sum-seven';

INSERT INTO question_misconception (question_id, misconception_key)
SELECT id, 'logic.quantifier_error'
FROM question WHERE external_key = 'logic-syllogism-quantifiers';

INSERT INTO question_misconception (question_id, misconception_key)
SELECT id, 'geometry.angle_sum_error'
FROM question WHERE external_key = 'geometry-isosceles-angles';

INSERT INTO question_misconception (question_id, misconception_key)
SELECT id, 'combinatorics.double_counting'
FROM question WHERE external_key = 'combinatorics-inclusion-exclusion-1-to-30';
