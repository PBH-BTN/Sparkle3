ALTER TABLE social_login_policy ADD COLUMN callback_origin text;
ALTER TABLE social_login_provider_config ADD COLUMN client_secret text;
