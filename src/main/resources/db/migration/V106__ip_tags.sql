CREATE TABLE ip_tags (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name varchar(64) NOT NULL UNIQUE,
    color varchar(7) NOT NULL CHECK (color ~ '^#[0-9a-fA-F]{6}$'),
    revision bigint NOT NULL DEFAULT 1
);

CREATE TABLE ip_tag_members (
    tag_id bigint NOT NULL REFERENCES ip_tags(id) ON DELETE CASCADE,
    subnet inet NOT NULL CHECK (subnet = network(subnet)::inet),
    PRIMARY KEY (tag_id, subnet)
);

CREATE INDEX ip_tag_members_subnet_idx ON ip_tag_members USING gist (subnet inet_ops);
