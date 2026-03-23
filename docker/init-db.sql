-- Sprint 1: Initialize single shared database for all services
-- All services share the 'gatewayx' database (created by POSTGRES_DB env var in docker-compose)

-- No additional databases needed.
-- The default 'gatewayx' database is created automatically via POSTGRES_DB in docker-compose.yml.
-- All services connect to this single database.
