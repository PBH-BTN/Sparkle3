INSERT INTO public.app_config_entries
    (config_key, config_value, value_type, config_group, source, sensitive, hot_reload)
VALUES
    ('sparkle.homepage-statistics-refresh.modules.ban-history.schedule', '0 */10 * * * *', 'string', 'sparkle.homepage-statistics-refresh', 'sql-default', false, true),
    ('sparkle.homepage-statistics-refresh.modules.active-apps.schedule', '0 */30 * * * *', 'string', 'sparkle.homepage-statistics-refresh', 'sql-default', false, true),
    ('sparkle.homepage-statistics-refresh.modules.swarm-tracker.schedule', '0 */20 * * * *', 'string', 'sparkle.homepage-statistics-refresh', 'sql-default', false, true),
    ('sparkle.homepage-statistics-refresh.modules.torrents.schedule', '0 */40 * * * *', 'string', 'sparkle.homepage-statistics-refresh', 'sql-default', false, true),
    ('sparkle.homepage-statistics-refresh.modules.network-charts.schedule', '0 */5 * * * *', 'string', 'sparkle.homepage-statistics-refresh', 'sql-default', false, true),
    ('sparkle.homepage-statistics-refresh.modules.companion-charts.schedule', '0 */5 * * * *', 'string', 'sparkle.homepage-statistics-refresh', 'sql-default', false, true),
    ('sparkle.homepage-statistics-refresh.modules.ip-flags.enabled', 'true', 'boolean', 'sparkle.homepage-statistics-refresh', 'sql-default', false, true),
    ('sparkle.homepage-statistics-refresh.modules.ip-flags.schedule', '0 * * * * *', 'string', 'sparkle.homepage-statistics-refresh', 'sql-default', false, true),
    ('sparkle.homepage-statistics-refresh.modules.ban-trends.enabled', 'true', 'boolean', 'sparkle.homepage-statistics-refresh', 'sql-default', false, true),
    ('sparkle.homepage-statistics-refresh.modules.ban-trends.schedule', '0 */10 * * * *', 'string', 'sparkle.homepage-statistics-refresh', 'sql-default', false, true)
ON CONFLICT (config_key) DO NOTHING;
