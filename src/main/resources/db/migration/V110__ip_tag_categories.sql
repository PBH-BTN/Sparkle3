CREATE TABLE ip_tag_categories (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name varchar(64) NOT NULL UNIQUE,
    icon varchar(64)
);

ALTER TABLE ip_tags
    ADD COLUMN category_id bigint REFERENCES ip_tag_categories(id) ON DELETE SET NULL,
    ADD COLUMN icon varchar(64),
    DROP CONSTRAINT ip_tags_name_key;

CREATE UNIQUE INDEX ip_tags_category_name_uidx ON ip_tags (category_id, name) NULLS NOT DISTINCT;
CREATE INDEX ip_tags_category_id_idx ON ip_tags (category_id);
