-- Remove incomplete builds left by an interrupted attempt before retrying this migration.
DROP INDEX CONCURRENTLY IF EXISTS public.swarm_tracker_analyse_covering_idx;
CREATE INDEX CONCURRENTLY swarm_tracker_analyse_covering_idx
    ON public.swarm_tracker (last_time_seen DESC)
    INCLUDE (peer_ip, torrent_id, to_peer_traffic, from_peer_traffic, peer_progress)
    WHERE to_peer_traffic > 0;

DROP INDEX CONCURRENTLY IF EXISTS public.swarm_tracker_gopeeddev_identity_idx;
CREATE INDEX CONCURRENTLY swarm_tracker_gopeeddev_identity_idx
    ON public.swarm_tracker (last_time_seen DESC, peer_ip, peer_id, peer_client_name)
    WHERE peer_id IS NOT NULL
      AND peer_client_name LIKE 'Gopeed%'
      AND peer_id NOT LIKE '-GP%';

CREATE INDEX IF NOT EXISTS ban_history_gopeeddev_identity_idx
    ON public.ban_history (populate_time DESC, peer_ip, peer_id, peer_client_name)
    WITH (timescaledb.transaction_per_chunk)
    WHERE peer_id IS NOT NULL
      AND peer_client_name LIKE 'Gopeed%'
      AND peer_id NOT LIKE '-GP%';

DROP INDEX CONCURRENTLY IF EXISTS public.swarm_tracker_first_time_seen_idx;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_swarm_tracker_peer_cidr;
DROP INDEX CONCURRENTLY IF EXISTS public.swarm_tracker_last_time_seen_asc_idx;
DROP INDEX CONCURRENTLY IF EXISTS public.swarm_tracker_overdownload_covering_idx;
DROP INDEX CONCURRENTLY IF EXISTS public.swarm_tracker_analyse_composite_idx;

ALTER TABLE public.swarm_tracker SET (
    autovacuum_vacuum_scale_factor = 0.02,
    autovacuum_vacuum_insert_scale_factor = 0.05
);
