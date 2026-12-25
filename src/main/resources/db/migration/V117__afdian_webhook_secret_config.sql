INSERT INTO public.app_config_entries
    (config_key, config_value, value_type, config_group, source, sensitive, hot_reload)
VALUES
    ('sparkle.afdian.webhook-secret', '', 'string', 'sparkle.afdian', 'sql-default', TRUE, TRUE)
ON CONFLICT (config_key) DO NOTHING;
