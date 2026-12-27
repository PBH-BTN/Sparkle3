INSERT INTO app_config_entries (config_key, config_value, value_type, config_group, source, sensitive, hot_reload)
VALUES ('sparkle.torrent.name-encryption-key', '', 'string',
        'sparkle.torrent', 'sql-default', true, true)
ON CONFLICT (config_key) DO NOTHING;
