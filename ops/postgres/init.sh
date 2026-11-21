#!/bin/sh
set -eu
# No secret values are arguments, SQL interpolation, source-controlled defaults or logs.
SHG_MIGRATOR_PASSWORD=$(cat /run/secrets/migrator_password)
SHG_RUNTIME_PASSWORD=$(cat /run/secrets/runtime_password)
export SHG_MIGRATOR_PASSWORD SHG_RUNTIME_PASSWORD
psql --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" --set ON_ERROR_STOP=1 <<'SQL'
\getenv migrator_password SHG_MIGRATOR_PASSWORD
\getenv runtime_password SHG_RUNTIME_PASSWORD
SELECT format('CREATE ROLE shg_migrator LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD %L', :'migrator_password') \gexec
SELECT format('CREATE ROLE shg_app LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD %L', :'runtime_password') \gexec
ALTER DATABASE shg OWNER TO shg_migrator;
ALTER SCHEMA public OWNER TO shg_migrator;
REVOKE ALL ON DATABASE shg FROM PUBLIC;
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
GRANT CONNECT ON DATABASE shg TO shg_migrator, shg_app;
CREATE EXTENSION IF NOT EXISTS btree_gist;
SQL
unset SHG_MIGRATOR_PASSWORD SHG_RUNTIME_PASSWORD
