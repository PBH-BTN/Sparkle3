ALTER TABLE ip_tags
    ADD COLUMN rule_count bigint NOT NULL DEFAULT 0,
    ADD COLUMN updated_at timestamptz;

UPDATE ip_tags t SET rule_count = counts.total
FROM (
    SELECT tag_id, count(*) AS total FROM (
        SELECT tag_id, subnet FROM ip_tag_members
        UNION
        SELECT s.tag_id, m.subnet FROM ip_tag_subscription_members m
        JOIN ip_tag_subscriptions s ON s.id = m.subscription_id
    ) networks GROUP BY tag_id
) counts WHERE t.id = counts.tag_id;
