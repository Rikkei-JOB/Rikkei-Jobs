-- Offer stores branch name, address and city as a snapshot (up to 615 characters).
ALTER TABLE offers ALTER COLUMN work_location TYPE VARCHAR(700);
