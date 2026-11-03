-- Which browser built the firmware for an identifier.
--
-- Recorded so that somebody who creates an account later can claim the devices
-- their browser built before accounts existed — see user-authentication.md. A
-- build that happens without this is a build that can never be claimed, which is
-- why it lands before anything that uses it.
--
-- The latest builder wins: rebuilding rewrites the row, as it already rewrites
-- built_at. Null for every build made before this column, and for a build whose
-- browser had not yet reported its token.

ALTER TABLE firmware_build ADD COLUMN IF NOT EXISTS built_by_client VARCHAR(64);
