CREATE TABLE bt_extension_samples (
    hour_utc bigint NOT NULL,
    batch_id text PRIMARY KEY,
    counts jsonb NOT NULL
);
CREATE INDEX bt_extension_samples_hour ON bt_extension_samples(hour_utc);

INSERT INTO app_config_entries (config_key, config_value, value_type, config_group, source, sensitive, hot_reload)
VALUES ('sparkle.bt-extensions.credentials', '', 'string', 'sparkle.bt-extensions', 'sql-default', true, true)
ON CONFLICT (config_key) DO NOTHING;
