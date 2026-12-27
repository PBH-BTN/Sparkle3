-- Run this migration outside a transaction (see the adjacent .sql.conf file):
-- TimescaleDB continuous aggregates, policies, and refresh_continuous_aggregate()
-- cannot execute inside a transaction block.
--
-- Replace the legacy JSONB bt_extension_samples table with a normalized
-- TimescaleDB hypertable, an hourly continuous aggregate, and 7-day compression.

DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_schema = 'public'
          AND table_name = 'bt_extension_samples'
          AND column_name = 'counts'
    ) THEN
        DROP INDEX IF EXISTS public.bt_extension_samples_hour;
        ALTER TABLE public.bt_extension_samples RENAME TO bt_extension_samples_legacy;
    END IF;

    IF EXISTS (
        SELECT 1
        FROM pg_constraint
        WHERE conrelid = to_regclass('public.bt_extension_samples_legacy')
          AND conname = 'bt_extension_samples_pkey'
    ) THEN
        ALTER TABLE public.bt_extension_samples_legacy
            RENAME CONSTRAINT bt_extension_samples_pkey TO bt_extension_samples_legacy_pkey;
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS public.bt_extension_local_rollups (
    hour_utc BIGINT PRIMARY KEY,
    collected_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS public.bt_extension_samples (
    bucket_time TIMESTAMPTZ NOT NULL,
    batch_id TEXT NOT NULL,
    extension_name TEXT NOT NULL,
    sample_count BIGINT NOT NULL CHECK (sample_count > 0),
    CONSTRAINT bt_extension_samples_pkey PRIMARY KEY (bucket_time, batch_id, extension_name)
);

SELECT create_hypertable(
    'public.bt_extension_samples',
    'bucket_time',
    chunk_time_interval => INTERVAL '1 day',
    create_default_indexes => FALSE,
    if_not_exists => TRUE
);

CREATE INDEX IF NOT EXISTS bt_extension_samples_bucket_ext_idx
    ON public.bt_extension_samples (bucket_time DESC, extension_name)
    INCLUDE (sample_count);

DO $$
BEGIN
    IF to_regclass('public.bt_extension_samples_legacy') IS NOT NULL THEN
        INSERT INTO public.bt_extension_local_rollups (hour_utc)
        SELECT DISTINCT hour_utc
        FROM public.bt_extension_samples_legacy
        WHERE batch_id = 'local-' || hour_utc
        ON CONFLICT (hour_utc) DO NOTHING;

        INSERT INTO public.bt_extension_samples (bucket_time, batch_id, extension_name, sample_count)
        SELECT
            to_timestamp(legacy.hour_utc * 3600.0),
            legacy.batch_id,
            kv.key,
            kv.value::bigint
        FROM public.bt_extension_samples_legacy legacy
        CROSS JOIN LATERAL jsonb_each_text(legacy.counts) kv(key, value)
        WHERE kv.key ~ '^[a-zA-Z0-9_.+-]{1,64}$'
          AND kv.value ~ '^[0-9]+$'
          AND kv.value::bigint > 0
        ON CONFLICT (bucket_time, batch_id, extension_name) DO NOTHING;

        DROP TABLE public.bt_extension_samples_legacy;
    END IF;
END $$;

ALTER TABLE public.bt_extension_samples SET (
    timescaledb.compress = true,
    timescaledb.compress_segmentby = 'extension_name',
    timescaledb.compress_orderby = 'bucket_time DESC, batch_id'
);

SELECT add_compression_policy(
    'public.bt_extension_samples',
    INTERVAL '7 days',
    if_not_exists => TRUE
);

SELECT add_retention_policy(
    'public.bt_extension_samples',
    INTERVAL '35 days',
    if_not_exists => TRUE
);

CREATE MATERIALIZED VIEW IF NOT EXISTS public.bt_extension_hourly_agg
WITH (timescaledb.continuous) AS
SELECT
    time_bucket(INTERVAL '1 hour', bucket_time) AS bucket,
    extension_name,
    SUM(sample_count) AS total_count
FROM public.bt_extension_samples
GROUP BY bucket, extension_name
WITH NO DATA;

CREATE INDEX IF NOT EXISTS bt_extension_hourly_agg_bucket_ext_idx
    ON public.bt_extension_hourly_agg (bucket DESC, extension_name)
    INCLUDE (total_count);

ALTER MATERIALIZED VIEW public.bt_extension_hourly_agg SET (
    timescaledb.compress = true,
    timescaledb.compress_segmentby = 'extension_name',
    timescaledb.compress_orderby = 'bucket DESC'
);

SELECT add_compression_policy(
    'public.bt_extension_hourly_agg',
    INTERVAL '7 days',
    if_not_exists => TRUE
);

SELECT add_continuous_aggregate_policy(
    'public.bt_extension_hourly_agg',
    start_offset => INTERVAL '3 days',
    end_offset => INTERVAL '1 hour',
    schedule_interval => INTERVAL '15 minutes',
    if_not_exists => TRUE
);

SELECT add_retention_policy(
    'public.bt_extension_hourly_agg',
    INTERVAL '35 days',
    if_not_exists => TRUE
);

CALL refresh_continuous_aggregate(
    'public.bt_extension_hourly_agg',
    time_bucket(INTERVAL '1 hour', NOW() - INTERVAL '31 days'),
    time_bucket(INTERVAL '1 hour', NOW())
);
