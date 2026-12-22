ALTER TABLE ip_tags
    ADD COLUMN approved boolean NOT NULL DEFAULT true;

ALTER TABLE ip_tag_members
    ADD COLUMN created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    ADD COLUMN expires_at timestamptz;

CREATE TABLE ip_tag_user_submissions (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tag_id bigint NOT NULL REFERENCES ip_tags(id) ON DELETE CASCADE,
    subnet inet NOT NULL CHECK (subnet = network(subnet)::inet),
    user_id bigint NOT NULL REFERENCES "user"(id) ON DELETE CASCADE,
    status varchar(16) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    reviewed_by bigint REFERENCES "user"(id) ON DELETE SET NULL,
    reviewed_at timestamptz,
    expires_at timestamptz,
    UNIQUE (tag_id, subnet, user_id)
);

CREATE INDEX ip_tag_user_submissions_status_idx ON ip_tag_user_submissions (status, created_at DESC);
CREATE INDEX ip_tag_user_submissions_tag_subnet_idx ON ip_tag_user_submissions (tag_id, subnet);
