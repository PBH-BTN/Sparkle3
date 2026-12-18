-- Rebuild dashboard_ban_daily_geo so it supports both legacy nested peer_geoip rows
-- and compact peer_geoip rows ({"as":4837,"city":410522,"country":"CN","network":{...}}).
-- Compact rows emit normalized keys (__geo__:<COUNTRY>:<CITY_CODE> or __geo_country__:<COUNTRY>)
-- which HomeStatisticsService translates via GeoIpCatalogService.

DROP MATERIALIZED VIEW IF EXISTS public.dashboard_ban_daily_geo;

CREATE MATERIALIZED VIEW public.dashboard_ban_daily_geo
WITH (timescaledb.continuous) AS
SELECT
    time_bucket(INTERVAL '1 day', populate_time) AS bucket,
    COALESCE(
        NULLIF(peer_geoip #>> '{city,cnCity}', ''),
        NULLIF(peer_geoip #>> '{city,name}', ''),
        CASE
            WHEN jsonb_typeof(peer_geoip -> 'city') = 'number'
                AND NULLIF(
                    CASE WHEN jsonb_typeof(peer_geoip -> 'country') = 'object'
                         THEN peer_geoip #>> '{country,iso}'
                         ELSE peer_geoip ->> 'country'
                    END, ''
                ) IS NOT NULL
            THEN '__geo__:' || UPPER(
                    CASE WHEN jsonb_typeof(peer_geoip -> 'country') = 'object'
                         THEN peer_geoip #>> '{country,iso}'
                         ELSE peer_geoip ->> 'country'
                    END
                 ) || ':' || CASE
                     WHEN UPPER(
                         CASE WHEN jsonb_typeof(peer_geoip -> 'country') = 'object'
                              THEN peer_geoip #>> '{country,iso}'
                              ELSE peer_geoip ->> 'country'
                         END
                     ) = 'CN' AND length(peer_geoip ->> 'city') >= 4
                     THEN LEFT(peer_geoip ->> 'city', 4)
                     ELSE peer_geoip ->> 'city'
                 END
            ELSE NULL
        END,
        NULLIF(peer_geoip #>> '{country,name}', ''),
        CASE
            WHEN NULLIF(
                CASE WHEN jsonb_typeof(peer_geoip -> 'country') = 'object'
                     THEN peer_geoip #>> '{country,iso}'
                     ELSE peer_geoip ->> 'country'
                END, ''
            ) IS NOT NULL
            THEN '__geo_country__:' || UPPER(
                CASE WHEN jsonb_typeof(peer_geoip -> 'country') = 'object'
                     THEN peer_geoip #>> '{country,iso}'
                     ELSE peer_geoip ->> 'country'
                END
            )
            ELSE NULL
        END,
        'Unknown'
    ) AS city,
    family(peer_ip) AS ip_version,
    COUNT(*)::bigint AS ban_count
FROM public.ban_history
GROUP BY bucket, city, ip_version
WITH NO DATA;

CREATE INDEX IF NOT EXISTS dashboard_ban_daily_geo_bucket_idx
    ON public.dashboard_ban_daily_geo (bucket DESC, ip_version, city)
    INCLUDE (ban_count);

ALTER MATERIALIZED VIEW public.dashboard_ban_daily_geo SET (
    timescaledb.compress = true,
    timescaledb.compress_segmentby = 'ip_version',
    timescaledb.compress_orderby = 'bucket DESC, city'
);

SELECT add_compression_policy(
    'public.dashboard_ban_daily_geo',
    INTERVAL '14 days',
    if_not_exists => TRUE
);

SELECT add_continuous_aggregate_policy(
    'public.dashboard_ban_daily_geo',
    start_offset => INTERVAL '3 days',
    end_offset => INTERVAL '1 hour',
    schedule_interval => INTERVAL '1 hour',
    if_not_exists => TRUE
);

SELECT add_retention_policy(
    'public.dashboard_ban_daily_geo',
    INTERVAL '35 days',
    if_not_exists => TRUE
);

CALL refresh_continuous_aggregate(
    'public.dashboard_ban_daily_geo',
    time_bucket(INTERVAL '1 day', NOW() - INTERVAL '31 days'),
    time_bucket(INTERVAL '1 day', NOW())
);
