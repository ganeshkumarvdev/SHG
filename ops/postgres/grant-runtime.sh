#!/bin/sh
set -eu
PGPASSWORD=$(cat /run/secrets/migrator_password)
export PGPASSWORD
psql --host db --username shg_migrator --dbname shg --set ON_ERROR_STOP=1 <<'SQL'
GRANT USAGE ON SCHEMA public TO shg_app;
SELECT format('GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE %I.%I TO shg_app', schemaname, tablename)
FROM pg_tables WHERE schemaname = 'public' AND tablename <> 'flyway_schema_history' \gexec
REVOKE ALL ON TABLE public.flyway_schema_history FROM shg_app;
SQL
unset PGPASSWORD
