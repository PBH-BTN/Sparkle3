CREATE TABLE public.heartbeat_ip_suspensions (
    app_id bigint NOT NULL REFERENCES public.userapp(id) ON DELETE CASCADE,
    suspended_at timestamptz NOT NULL,
    unban_at timestamptz NOT NULL,
    lookback_ms bigint NOT NULL,
    ip_count bigint NOT NULL,
    ip_limit bigint NOT NULL,
    PRIMARY KEY (app_id, suspended_at)
);

INSERT INTO public.app_config_entries (config_key, config_value, value_type, config_group, source, hot_reload)
VALUES
    ('sparkle.ping.heartbeat.volume-risk-lookback-ms', '86400000', 'number', 'sparkle.ping', 'sql-default', true),
    ('sparkle.ping.heartbeat.volume-risk-auto-ban-enabled', 'false', 'boolean', 'sparkle.ping', 'sql-default', true),
    ('sparkle.ping.heartbeat.volume-risk-ban-duration-ms', '86400000', 'number', 'sparkle.ping', 'sql-default', true),
    ('sparkle.ping.heartbeat.volume-risk-ban-subject', 'BTN 应用已暂停上报 / BTN submissions suspended', 'string', 'sparkle.ping', 'sql-default', true),
    ('sparkle.ping.heartbeat.volume-risk-ban-body', '你的 BTN 应用 {{appId}} 在最近 {{lookback}} 内有 {{ipCount}} 个不同的心跳来源 IP，超过了 {{threshold}} 个 IP 的限制。
该应用已暂停上报，将于 {{unbanAt}} 自动恢复。请检查是否有多台设备共用该应用的凭据。

Your BTN app {{appId}} sent heartbeats from {{ipCount}} unique IPs in the last {{lookback}}, exceeding the limit of {{threshold}}.
Submissions are paused until {{unbanAt}}. Check whether multiple devices share this app’s credentials.

心跳来源 IP（最多 30 个）/ Heartbeat IPs (up to 30)
{{ipList}}', 'string', 'sparkle.ping', 'sql-default', true)
ON CONFLICT (config_key) DO NOTHING;
