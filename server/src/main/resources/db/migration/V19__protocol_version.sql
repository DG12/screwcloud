-- The packet format each reading arrived in: 1, 2, or 3 for a sealed packet.
-- Lets the device page say whether its latest packet was encrypted. Rows from
-- before this stay null, which the page shows as not known.

ALTER TABLE measurement_sample ADD COLUMN IF NOT EXISTS protocol_version INTEGER;
