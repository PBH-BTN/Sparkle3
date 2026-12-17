-- Remove incomplete builds left by an interrupted attempt before retrying this migration.
DROP INDEX CONCURRENTLY IF EXISTS public.swarm_tracker_peer_id_prefix_last_seen_idx;
CREATE INDEX CONCURRENTLY swarm_tracker_peer_id_prefix_last_seen_idx
    ON public.swarm_tracker (peer_id varchar_pattern_ops, last_time_seen DESC, id DESC);
