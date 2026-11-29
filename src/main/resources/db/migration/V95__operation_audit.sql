CREATE TABLE public.operation_audit_events (
    occurred_at timestamptz NOT NULL,
    id uuid NOT NULL,
    request_id uuid NOT NULL,
    actor_role text NOT NULL,
    module text NOT NULL,
    operation text NOT NULL,
    action text NOT NULL,
    outcome text NOT NULL,
    target_type text NOT NULL,
    public_target_id text,
    has_actor boolean NOT NULL,
    private_target_links integer NOT NULL CHECK (private_target_links >= 0),
    PRIMARY KEY (occurred_at, id)
);

SELECT create_hypertable('public.operation_audit_events', 'occurred_at',
    chunk_time_interval => INTERVAL '6 hours', create_default_indexes => false);

CREATE INDEX operation_audit_request_idx ON public.operation_audit_events (request_id, occurred_at DESC);
CREATE INDEX operation_audit_module_idx ON public.operation_audit_events (module, occurred_at DESC);

ALTER TABLE public.operation_audit_events SET (
    timescaledb.compress,
    timescaledb.compress_segmentby = 'module',
    timescaledb.compress_orderby = 'occurred_at DESC, id DESC'
);
SELECT add_compression_policy('public.operation_audit_events', INTERVAL '1 day',
    schedule_interval => INTERVAL '1 hour');
SELECT add_retention_policy('public.operation_audit_events', INTERVAL '30 days',
    schedule_interval => INTERVAL '1 hour');

-- Do not put user identifiers in the compressed event payload. Removing a link
-- leaves the event intact and does not require a write to a compressed chunk.
CREATE TABLE public.operation_audit_identities (
    occurred_at timestamptz NOT NULL,
    event_id uuid NOT NULL,
    subject text NOT NULL CHECK (subject IN ('ACTOR', 'TARGET')),
    user_id bigint NOT NULL REFERENCES public."user" (id) ON DELETE CASCADE,
    target_id text,
    PRIMARY KEY (occurred_at, event_id, subject, user_id)
);

CREATE INDEX operation_audit_identity_user_idx ON public.operation_audit_identities (user_id, occurred_at DESC);
CREATE INDEX operation_audit_identity_target_idx ON public.operation_audit_identities (target_id, occurred_at DESC)
    WHERE target_id IS NOT NULL;

CREATE PROCEDURE public.expire_operation_audit_identities(job_id integer, config jsonb)
LANGUAGE SQL
AS $$
    DELETE FROM public.operation_audit_identities
    WHERE occurred_at < now() - INTERVAL '30 days';
$$;

SELECT add_job('public.expire_operation_audit_identities', INTERVAL '1 hour');
