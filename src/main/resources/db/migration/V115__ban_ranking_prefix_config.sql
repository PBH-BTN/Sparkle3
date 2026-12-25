INSERT INTO public.app_config_entries
    (config_key, config_value, value_type, config_group, source, sensitive, hot_reload)
VALUES
    ('sparkle.ranking.ban.ipv4-prefix', '24', 'number', 'sparkle.ranking', 'sql-default', false, true),
    ('sparkle.ranking.ban.ipv6-prefix', '56', 'number', 'sparkle.ranking', 'sql-default', false, true)
ON CONFLICT (config_key) DO NOTHING;
