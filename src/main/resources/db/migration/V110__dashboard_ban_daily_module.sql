-- Run this migration outside a transaction (see the adjacent .sql.conf file):
-- TimescaleDB continuous aggregates, policies, and refresh_continuous_aggregate()
-- cannot execute inside a transaction block.
-- Home dashboard daily ban counts grouped by module_name.

CREATE MATERIALIZED VIEW IF NOT EXISTS public.dashboard_ban_daily_module
WITH (timescaledb.continuous) AS
SELECT
    time_bucket(INTERVAL '1 day', populate_time) AS bucket,
    COALESCE(NULLIF(module_name, ''), 'Unknown') AS module_name,
    COUNT(*)::bigint AS ban_count
FROM public.ban_history
GROUP BY bucket, module_name
WITH NO DATA;

CREATE INDEX IF NOT EXISTS dashboard_ban_daily_module_bucket_idx
    ON public.dashboard_ban_daily_module (bucket DESC, module_name)
    INCLUDE (ban_count);

ALTER MATERIALIZED VIEW public.dashboard_ban_daily_module SET (
    timescaledb.compress = true,
    timescaledb.compress_orderby = 'bucket DESC, module_name'
);

SELECT add_compression_policy(
    'public.dashboard_ban_daily_module',
    INTERVAL '14 days',
    if_not_exists => TRUE
);

SELECT add_continuous_aggregate_policy(
    'public.dashboard_ban_daily_module',
    start_offset => INTERVAL '3 days',
    end_offset => INTERVAL '1 hour',
    schedule_interval => INTERVAL '1 hour',
    if_not_exists => TRUE
);

SELECT add_retention_policy(
    'public.dashboard_ban_daily_module',
    INTERVAL '95 days',
    if_not_exists => TRUE
);

CALL refresh_continuous_aggregate(
    'public.dashboard_ban_daily_module',
    time_bucket(INTERVAL '1 day', NOW() - INTERVAL '31 days'),
    time_bucket(INTERVAL '1 day', NOW())
);
