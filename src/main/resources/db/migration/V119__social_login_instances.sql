CREATE TABLE social_login_provider (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    instance_key varchar(64) UNIQUE NOT NULL CHECK (instance_key ~ '^[a-z][a-z0-9_-]{0,63}$'),
    provider_type varchar(32) NOT NULL,
    display_name varchar(100) NOT NULL CHECK (btrim(display_name) <> ''),
    callback_path varchar(255) UNIQUE CHECK (callback_path ~ '^/(login/oauth2/code|auth/callback)/[a-zA-Z0-9_-]+$'),
    sort_order integer NOT NULL DEFAULT 0,
    icon_url text CHECK (length(icon_url) <= 2048 AND icon_url LIKE 'https://%'),
    background_color varchar(7) CHECK (background_color ~ '^#[0-9a-fA-F]{6}$'),
    text_color varchar(7) CHECK (text_color ~ '^#[0-9a-fA-F]{6}$'),
    enabled boolean NOT NULL DEFAULT false,
    allow_login boolean NOT NULL DEFAULT true,
    allow_registration boolean NOT NULL DEFAULT false,
    allow_binding boolean NOT NULL DEFAULT true,
    archived_at timestamptz,
    active_version integer,
    usable boolean GENERATED ALWAYS AS
        (enabled AND allow_login AND archived_at IS NULL AND active_version IS NOT NULL) STORED,
    UNIQUE (id, usable)
);

CREATE TABLE social_login_provider_config (
    provider_id uuid NOT NULL REFERENCES social_login_provider(id),
    version integer NOT NULL CHECK (version > 0),
    settings jsonb NOT NULL CHECK (jsonb_typeof(settings) = 'object'),
    encrypted_credentials bytea,
    verified_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (provider_id, version)
);
ALTER TABLE social_login_provider ADD FOREIGN KEY (id, active_version)
    REFERENCES social_login_provider_config(provider_id, version);

INSERT INTO social_login_provider(instance_key, provider_type, display_name, callback_path, allow_registration)
VALUES ('github', 'GITHUB', 'GitHub', '/login/oauth2/code/github', true);
INSERT INTO social_login_provider_config(provider_id, version, settings)
SELECT id, 1, '{"source":"deployment"}' FROM social_login_provider;
UPDATE social_login_provider SET enabled = true, active_version = 1 WHERE instance_key = 'github';

-- Move the protected reference under SELECT FOR UPDATE before retiring its target.
CREATE TABLE social_login_policy (
    singleton boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    protected_provider uuid NOT NULL,
    required_usable boolean NOT NULL DEFAULT true CHECK (required_usable),
    FOREIGN KEY (protected_provider, required_usable) REFERENCES social_login_provider(id, usable)
);
INSERT INTO social_login_policy(protected_provider) SELECT id FROM social_login_provider WHERE instance_key = 'github';

ALTER TABLE user_rel
    -- platform is the immutable instance key, including the existing github key.
    ADD COLUMN issuer text,
    ADD COLUMN last_login_at timestamptz,
    ADD COLUMN email_verified boolean NOT NULL DEFAULT false,
    ALTER COLUMN platform_user_email DROP NOT NULL,
    ALTER COLUMN platform_user_login DROP NOT NULL;
CREATE INDEX user_rel_owner_provider_idx ON user_rel(bind_user_id, platform);
