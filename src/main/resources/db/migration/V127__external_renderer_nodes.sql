ALTER TABLE signature_renderer_nodes RENAME TO external_renderer_nodes;

ALTER TABLE external_renderer_nodes
    ADD COLUMN delivery_mode VARCHAR(32) NOT NULL DEFAULT 'PROXY',
    ADD COLUMN public_base_url VARCHAR(512) NOT NULL DEFAULT '';

ALTER INDEX idx_signature_renderer_nodes_enabled RENAME TO idx_external_renderer_nodes_enabled;

UPDATE signature_templates
SET output_format = 'webp'
WHERE built_in = TRUE AND output_format = 'png';
