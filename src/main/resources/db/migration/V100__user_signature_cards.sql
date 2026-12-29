CREATE TABLE signature_templates (
    id BIGSERIAL PRIMARY KEY,
    code VARCHAR(64) NOT NULL UNIQUE,
    name VARCHAR(128) NOT NULL,
    description TEXT NOT NULL DEFAULT '',
    width INT NOT NULL,
    height INT NOT NULL,
    scale_factor NUMERIC(3, 2) NOT NULL DEFAULT 1.00,
    output_format VARCHAR(16) NOT NULL DEFAULT 'png',
    slots_schema JSONB NOT NULL DEFAULT '[]'::jsonb,
    html_template TEXT NOT NULL,
    css_content TEXT NOT NULL DEFAULT '',
    js_content TEXT NOT NULL DEFAULT '',
    built_in BOOLEAN NOT NULL DEFAULT FALSE,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    sort_order INT NOT NULL DEFAULT 0,
    version INT NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE user_signature_cards (
    id BIGSERIAL PRIMARY KEY,
    public_token VARCHAR(64) NOT NULL UNIQUE,
    user_id BIGINT NOT NULL REFERENCES "user"(id) ON DELETE CASCADE,
    template_id BIGINT NOT NULL REFERENCES signature_templates(id) ON DELETE RESTRICT,
    title VARCHAR(128) NOT NULL,
    slot_bindings JSONB NOT NULL DEFAULT '{}'::jsonb,
    custom_options JSONB NOT NULL DEFAULT '{}'::jsonb,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    view_count BIGINT NOT NULL DEFAULT 0,
    click_count BIGINT NOT NULL DEFAULT 0,
    config_version INT NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE signature_renderer_nodes (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(128) NOT NULL,
    base_url VARCHAR(512) NOT NULL,
    secret_key VARCHAR(256) NOT NULL,
    base_weight INT NOT NULL DEFAULT 100,
    timeout_ms INT NOT NULL DEFAULT 8000,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_user_signature_cards_user_id_created
    ON user_signature_cards (user_id, created_at DESC);

CREATE INDEX idx_user_signature_cards_template_id
    ON user_signature_cards (template_id);

CREATE INDEX idx_signature_renderer_nodes_enabled
    ON signature_renderer_nodes (enabled, id);
