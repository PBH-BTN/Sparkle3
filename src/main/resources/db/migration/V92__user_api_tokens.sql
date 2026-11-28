CREATE TABLE public.user_api_tokens (
    id UUID PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES public."user" (id) ON DELETE CASCADE,
    name VARCHAR(80) NOT NULL,
    prefix VARCHAR(12) NOT NULL,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ,
    CHECK (expires_at IS NULL OR expires_at > created_at)
);

CREATE INDEX user_api_tokens_owner_created_idx
    ON public.user_api_tokens (user_id, created_at DESC, id);
