#!/bin/bash
# Creates Keycloak's own database and user on the same PostgreSQL server as the application data.
# Run by the postgres image only when its data volume is empty (first start).
# The user and password come from KEYCLOAK_DB_USER / KEYCLOAK_DB_PASSWORD (projI/.env).
set -euo pipefail

psql -v ON_ERROR_STOP=1 --username "${POSTGRES_USER}" --dbname "${POSTGRES_DB}" \
    -v kc_user="${KEYCLOAK_DB_USER}" -v kc_password="${KEYCLOAK_DB_PASSWORD}" <<'SQL'
CREATE ROLE :"kc_user" LOGIN PASSWORD :'kc_password';
CREATE DATABASE keycloak OWNER :"kc_user";
SQL
