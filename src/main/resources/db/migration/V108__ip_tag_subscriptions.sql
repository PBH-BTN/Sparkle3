CREATE TABLE ip_tag_subscriptions (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tag_id bigint NOT NULL REFERENCES ip_tags(id) ON DELETE CASCADE,
    url text NOT NULL,
    UNIQUE (tag_id, url)
);

CREATE TABLE ip_tag_subscription_members (
    subscription_id bigint NOT NULL REFERENCES ip_tag_subscriptions(id) ON DELETE CASCADE,
    subnet inet NOT NULL CHECK (subnet = network(subnet)::inet),
    PRIMARY KEY (subscription_id, subnet)
);

CREATE INDEX ip_tag_subscription_members_idx ON ip_tag_subscription_members USING gist (subnet inet_ops);
