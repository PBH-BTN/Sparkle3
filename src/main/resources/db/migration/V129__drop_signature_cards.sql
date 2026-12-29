DROP TABLE IF EXISTS user_signature_cards;
DROP TABLE IF EXISTS signature_templates;

DELETE FROM app_config_entries WHERE config_key LIKE 'sparkle.signature.%';
