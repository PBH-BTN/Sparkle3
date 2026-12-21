ALTER TABLE public.rules
    ADD COLUMN starts_at TIMESTAMPTZ,
    ADD COLUMN ends_at TIMESTAMPTZ,
    ADD CONSTRAINT rules_valid_window CHECK (starts_at IS NULL OR ends_at IS NULL OR starts_at < ends_at);
