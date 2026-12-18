ALTER TABLE public.ban_replay_application_suspensions
    ADD COLUMN unban_at timestamptz,
    ADD COLUMN ban_duration_ms bigint;

INSERT INTO public.app_config_entries (config_key, config_value, value_type, config_group, source, hot_reload)
VALUES
    ('sparkle.ping.sync-banhistory.replay-suspension.ban-duration-ms', '259200000', 'number', 'sparkle.ping', 'sql-default', true)
ON CONFLICT (config_key) DO NOTHING;

UPDATE public.app_config_entries
SET config_value = '259200000'
WHERE config_key = 'sparkle.ping.heartbeat.volume-risk-ban-duration-ms'
  AND source = 'sql-default'
  AND config_value = '86400000';

UPDATE public.app_config_entries
SET config_value = '{{recipientName}}，您好：

您的 BTN 应用 {{appId}} 因重传超过上限，已停止接收上报，将于 {{unbanAt}} 自动恢复。该应用仍可获取规则和查询数据。
最近 {{windowDays}} 个 UTC 日捕捉到 {{replayBatches}} 次重传，共 {{replayLogs}} 条重传日志。
请检查客户端为何反复提交已上报的封禁日志。

Your BTN application {{appId}} has been suspended from submitting data because it exceeded a replay limit.
Submissions are paused until {{unbanAt}}. The application can still fetch rules and query data.
In the last {{windowDays}} UTC days, {{replayBatches}} submissions contained {{replayLogs}} replayed logs.
Check why the client is resending previously reported bans.'
WHERE config_key = 'sparkle.ping.sync-banhistory.replay-suspension.email-body'
  AND source = 'sql-default';
