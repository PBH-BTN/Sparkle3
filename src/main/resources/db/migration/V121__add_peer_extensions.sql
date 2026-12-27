-- Add nullable JSONB extensions column to ban_history (compressed TimescaleDB hypertable)
-- and swarm_tracker. Adding a nullable column without a non-null DEFAULT is supported
-- in-place on compressed TimescaleDB hypertables without decompressing existing chunks.
ALTER TABLE public.ban_history
    ADD COLUMN IF NOT EXISTS extensions JSONB;

ALTER TABLE public.swarm_tracker
    ADD COLUMN IF NOT EXISTS extensions JSONB;
