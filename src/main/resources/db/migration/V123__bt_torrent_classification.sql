CREATE TABLE bt_torrent_classification (
    torrent_id bigint PRIMARY KEY REFERENCES torrent(id) ON DELETE CASCADE,
    tags jsonb NOT NULL CHECK (jsonb_typeof(tags) = 'array')
);

INSERT INTO app_config_entries (config_key, config_value, value_type, config_group, source, sensitive, hot_reload)
VALUES ('sparkle.bt-extensions.classifier', '{"enabled":false,"tags":[],"rules":[]}', 'string',
        'sparkle.bt-extensions', 'sql-default', false, true)
ON CONFLICT (config_key) DO NOTHING;
