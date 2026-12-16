-- Run before V7 adds the unique key. Preserve every evaluation and its scores.
CREATE TABLE legacy_internship_evaluation_duplicates (
    evaluation_id UUID PRIMARY KEY REFERENCES evaluations(id),
    original_batch_id UUID NOT NULL,
    canonical_evaluation_id UUID NOT NULL REFERENCES evaluations(id)
);

INSERT INTO legacy_internship_evaluation_duplicates (evaluation_id, original_batch_id, canonical_evaluation_id)
SELECT id, batch_id, canonical_id
FROM (
    SELECT id, batch_id, FIRST_VALUE(id) OVER (
        PARTITION BY user_id, batch_id, mentor_id
        ORDER BY CASE WHEN status = 'SUBMITTED' THEN 0 ELSE 1 END,
                 submitted_at DESC NULLS LAST, updated_at DESC, id
    ) AS canonical_id
    FROM evaluations
    WHERE context = 'INTERNSHIP' AND batch_id IS NOT NULL
) ranked
WHERE id <> canonical_id;

UPDATE evaluations SET batch_id = NULL
WHERE id IN (SELECT evaluation_id FROM legacy_internship_evaluation_duplicates);
