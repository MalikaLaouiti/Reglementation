#!/bin/bash
# One database and one owner per service: a service user cannot read another
# service's database, so a cross-database query fails by design.
set -e
for svc in reglement arbitrage discipline notification; do
  pw_var="$(echo "$svc" | tr a-z A-Z)_DB_PASSWORD"
  psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" <<SQL
CREATE USER $svc WITH PASSWORD '${!pw_var}';
CREATE DATABASE ${svc}_db OWNER $svc;
REVOKE ALL ON DATABASE ${svc}_db FROM PUBLIC;
SQL
done
# Legal archive written with XA by discipline-service (README G-32).
psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" <<SQL
CREATE DATABASE archive_db OWNER discipline;
REVOKE ALL ON DATABASE archive_db FROM PUBLIC;
SQL
