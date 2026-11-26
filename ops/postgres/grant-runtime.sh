#!/bin/sh
set -eu
PGPASSWORD=$(cat /run/secrets/migrator_password)
export PGPASSWORD
psql --host db --username shg_migrator --dbname shg --set ON_ERROR_STOP=1 <<'SQL'
GRANT USAGE ON SCHEMA public TO shg_app;
SELECT format('GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE %I.%I TO shg_app', schemaname, tablename)
FROM pg_tables WHERE schemaname = 'public' AND tablename <> 'flyway_schema_history' \gexec
-- Application projections are views, so pg_tables deliberately does not cover them.
-- Grant only SELECT on reviewed financial read projections, never view DML.
SELECT format('GRANT SELECT ON TABLE %I.%I TO shg_app', schemaname, viewname)
FROM pg_views WHERE schemaname = 'public' AND viewname IN ('effective_repayment_allocations','active_bank_reconciliation_matches','reconciliation_ledger_events','reporting_loan_facts','reporting_installment_balances','reporting_payment_facts') \gexec
REVOKE ALL ON TABLE public.flyway_schema_history FROM shg_app;
SQL
unset PGPASSWORD
