-- NULL marks a checkpoint written before it also represented the Swarm event.
-- Keep this metadata-only: legacy rows are converted on report or expire normally.
ALTER TABLE public.user_lifetime_traffic_checkpoint
    ADD COLUMN last_observed_at timestamptz;
