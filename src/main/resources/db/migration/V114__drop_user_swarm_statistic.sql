DROP TABLE IF EXISTS user_swarm_statistic;
DELETE FROM app_config_entries WHERE config_key = 'sparkle.swarm-statistics-track.refresh-interval-minutes';
