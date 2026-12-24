#!/usr/bin/env bash
# Crea las bases de desarrollo (construmax) y de pruebas (construmax_test) en PostgreSQL local.
# Las tablas y la semilla las crea Flyway al arrancar la API o al ejecutar las pruebas.
# Uso: PGUSER=postgres PGPASSWORD=... scripts/crear_bases.sh [propietario]
set -euo pipefail
OWNER="${1:-${PGUSER:-postgres}}"
HOST="${PGHOST:-localhost}"
for DB in construmax construmax_test; do
  if psql -h "$HOST" -d postgres -tAc "SELECT 1 FROM pg_database WHERE datname='$DB'" | grep -q 1; then
    echo "Ya existe: $DB"
  else
    psql -h "$HOST" -d postgres -c "CREATE DATABASE $DB OWNER \"$OWNER\""
    echo "Creada: $DB (propietario $OWNER)"
  fi
done
