-- KLX Learning Hub - baseline migration (F0 bootstrap).
-- Runs as the schema owner (hub_owner); the application role (hub_app) gets DML through
-- default privileges set by infra/db/init/01-roles.sh.
-- Domain tables arrive in V2+ (ARCHITECTURE.md §5.3).

-- Processing state flags, e.g. INITIALIZED, which suppresses notifications on first load (ADR-12).
CREATE TABLE system_state (
    state_key   text        PRIMARY KEY,
    state_value text        NOT NULL,
    updated_at  timestamptz NOT NULL DEFAULT now()
);

INSERT INTO system_state (state_key, state_value) VALUES ('INITIALIZED', 'false');
