CREATE TABLE abuseipdb_report_templates (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    categories_json TEXT NOT NULL,
    comment_template TEXT NOT NULL,
    sort_order INT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE abuseipdb_report_policies (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(160) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT FALSE,
    source_type VARCHAR(32) NOT NULL,
    source_key VARCHAR(255) NOT NULL,
    submit_mode VARCHAR(32) NOT NULL DEFAULT 'AUTO_BULK',
    categories_json TEXT NOT NULL,
    comment_template TEXT,
    min_ban_count INT NOT NULL DEFAULT 0,
    min_distinct_apps INT NOT NULL DEFAULT 0,
    ban_window_hours INT NOT NULL DEFAULT 24,
    include_user_tags BOOLEAN NOT NULL DEFAULT FALSE,
    include_subscriptions BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE abuseipdb_report_batches (
    id BIGSERIAL PRIMARY KEY,
    mode VARCHAR(32) NOT NULL,
    policy_id BIGINT REFERENCES abuseipdb_report_policies(id) ON DELETE SET NULL,
    trigger_source VARCHAR(255) NOT NULL,
    dry_run BOOLEAN NOT NULL DEFAULT TRUE,
    status VARCHAR(32) NOT NULL,
    total_count INT NOT NULL DEFAULT 0,
    submitted_count INT NOT NULL DEFAULT 0,
    skipped_count INT NOT NULL DEFAULT 0,
    failed_count INT NOT NULL DEFAULT 0,
    rate_limit_remaining INT,
    error_summary TEXT,
    operator_id BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    finished_at TIMESTAMPTZ
);

CREATE TABLE abuseipdb_report_records (
    id BIGSERIAL PRIMARY KEY,
    batch_id BIGINT NOT NULL REFERENCES abuseipdb_report_batches(id) ON DELETE CASCADE,
    policy_id BIGINT REFERENCES abuseipdb_report_policies(id) ON DELETE SET NULL,
    ip VARCHAR(64) NOT NULL,
    source_type VARCHAR(32) NOT NULL,
    source_name VARCHAR(255),
    categories_json TEXT NOT NULL,
    comment TEXT,
    status VARCHAR(32) NOT NULL,
    error_summary TEXT,
    operator_id BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    reported_at TIMESTAMPTZ
);

CREATE INDEX idx_abuseipdb_records_ip_status_reported
    ON abuseipdb_report_records (ip, status, reported_at DESC);
CREATE INDEX idx_abuseipdb_records_batch
    ON abuseipdb_report_records (batch_id);
CREATE INDEX idx_abuseipdb_records_status_created
    ON abuseipdb_report_records (status, created_at);
CREATE INDEX idx_abuseipdb_batches_created
    ON abuseipdb_report_batches (created_at DESC);

INSERT INTO abuseipdb_report_templates (name, categories_json, comment_template, sort_order) VALUES
    (
        'Protocol Cheat / Fake Client',
        '[15,17,19]',
        '[PeerBanHelper BTN] Abusive BitTorrent peer matched {{sourceType}} {{ruleName}}{{tagName}} ({{banCount}} bans across {{distinctApps}} nodes in {{banWindow}}; clients: {{topClients}}).',
        10
    ),
    (
        'Datacenter Leeching / Bad Bot',
        '[19,20]',
        '[PeerBanHelper BTN] Automated malicious BitTorrent peer from {{asn}} ({{country}}) triggered {{ruleName}}{{tagName}} ({{banCount}} bans across {{distinctApps}} nodes in {{banWindow}}).',
        20
    ),
    (
        'High-Concurrency Flood / Scan',
        '[4,14,19]',
        '[PeerBanHelper BTN] Abnormal connection flood or scanning behavior detected via {{sourceType}} {{ruleName}}{{tagName}} ({{banCount}} bans in {{banWindow}}; modules: {{topModules}}).',
        30
    );
