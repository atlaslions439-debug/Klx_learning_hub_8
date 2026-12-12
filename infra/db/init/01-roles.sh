#!/bin/sh
# Runs once, when the database volume is first initialised.
# Least privilege (SECURITY_ANALYSIS.md §5.D):
#   hub_owner - owns schema "hub", runs Flyway migrations (DDL).
#   hub_app   - application runtime role: DML only, no DDL.
#               Audit-table restrictions (INSERT/SELECT only) are applied by migrations.
set -eu

psql -v ON_ERROR_STOP=1 \
     --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
     -v app_user="$DB_APP_USER" -v app_password="$DB_APP_PASSWORD" \
     -v owner_user="$POSTGRES_USER" -v db_name="$POSTGRES_DB" <<'EOSQL'
CREATE ROLE :"app_user" LOGIN PASSWORD :'app_password'
  NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT;

REVOKE ALL ON DATABASE :"db_name" FROM PUBLIC;
GRANT CONNECT ON DATABASE :"db_name" TO :"app_user";

REVOKE CREATE ON SCHEMA public FROM PUBLIC;

CREATE SCHEMA IF NOT EXISTS hub AUTHORIZATION :"owner_user";
GRANT USAGE ON SCHEMA hub TO :"app_user";

ALTER DEFAULT PRIVILEGES FOR ROLE :"owner_user" IN SCHEMA hub
  GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO :"app_user";
ALTER DEFAULT PRIVILEGES FOR ROLE :"owner_user" IN SCHEMA hub
  GRANT USAGE, SELECT ON SEQUENCES TO :"app_user";
EOSQL
