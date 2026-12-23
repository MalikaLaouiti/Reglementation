#!/bin/bash
# One database and one owner per service: a service user cannot read another
# service's database, so a cross-database query fails by design.
# Runs on a new volume. Safe to run again on an old one, to add the databases of new services:
#   docker compose exec postgres bash /docker-entrypoint-initdb.d/init.sh
set -e
base() { # name, owner
  psql -v ON_ERROR_STOP=1 --username "${POSTGRES_USER:-postgres}" <<SQL
SELECT 'CREATE DATABASE $1 OWNER $2' WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = '$1') \gexec
REVOKE ALL ON DATABASE $1 FROM PUBLIC;
SQL
}
for svc in reglement arbitrage discipline notification; do
  pw_var="$(echo "$svc" | tr a-z A-Z)_DB_PASSWORD"
  psql -v ON_ERROR_STOP=1 --username "${POSTGRES_USER:-postgres}" <<SQL
SELECT 'CREATE USER $svc' WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = '$svc') \gexec
ALTER USER $svc WITH PASSWORD '${!pw_var}';
SQL
  base "${svc}_db" "$svc"
done
# Legal archive written with XA by discipline-service (audit G-32).
base archive_db discipline
