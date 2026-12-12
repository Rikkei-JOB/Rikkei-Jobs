-- DEV/TEST only. Explicit DG-01 UUID to PM-code mapping.
INSERT INTO assessment.internship_batch_links(evaluation_batch_id,pm_batch_id)
VALUES ('85000000-0000-0000-0000-000000000001','IOC-JB-2026-09')
ON CONFLICT(evaluation_batch_id) DO UPDATE SET pm_batch_id=EXCLUDED.pm_batch_id;

