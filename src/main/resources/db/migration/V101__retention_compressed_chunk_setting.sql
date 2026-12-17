INSERT INTO app_config_entries (config_key, config_value, value_type, config_group, source, hot_reload)
VALUES
    ('sparkle.retention.cleanup-include-compressed-chunks', 'false', 'boolean', 'sparkle.retention', 'sql-default', true)
ON CONFLICT (config_key) DO NOTHING;
