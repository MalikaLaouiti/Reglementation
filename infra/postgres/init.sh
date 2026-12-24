#!/bin/bash
# One database and one owner per service: a service user cannot read another
# service's database, so a cross-database query fails by design.
# Runs on a new volume. Safe to run again on an old one, to add the databases of new services:
#   docker compose exec postgres bash /docker-entrypoint-initdb.d/init.sh
set -e
for svc in reglement arbitrage discipline notification; do
  pw_var="$(echo "$svc" | tr a-z A-Z)_DB_PASSWORD"
  psql -v ON_ERROR_STOP=1 --username "${POSTGRES_USER:-postgres}" <<SQL
SELECT 'CREATE USER $svc' WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = '$svc') \gexec
ALTER USER $svc WITH PASSWORD '${!pw_var}';
SELECT 'CREATE DATABASE ${svc}_db OWNER $svc' WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = '${svc}_db') \gexec
REVOKE ALL ON DATABASE ${svc}_db FROM PUBLIC;
SQL
done
