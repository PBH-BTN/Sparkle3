INSERT INTO public.app_config_entries
    (config_key, config_value, value_type, config_group, source, sensitive, hot_reload)
VALUES
    ('sparkle.ping.sync-banhistory.repeat-ban-window-ms', '900000', 'number', 'sparkle.ping', 'sql-default', false, true),
    ('sparkle.ping.sync-banhistory.repeat-ban-quiet-ms', '3600000', 'number', 'sparkle.ping', 'sql-default', false, true),
    ('sparkle.ping.sync-banhistory.replay-window-days', '7', 'number', 'sparkle.ping', 'sql-default', false, true)
ON CONFLICT (config_key) DO NOTHING;
