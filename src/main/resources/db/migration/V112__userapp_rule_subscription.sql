ALTER TABLE userapp
    ADD COLUMN use_managed_rules BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN rule_filter_mode VARCHAR(16) NOT NULL DEFAULT 'BLACKLIST'
        CHECK (rule_filter_mode IN ('BLACKLIST', 'WHITELIST')),
    ADD COLUMN rule_filter_sets JSONB NOT NULL DEFAULT '[]'::jsonb;
