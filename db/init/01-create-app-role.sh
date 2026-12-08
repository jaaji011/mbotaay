#!/bin/sh
# Crée le rôle applicatif NON propriétaire (donc soumis à la Row Level Security).
# Exécuté une seule fois, à l'initialisation du volume PostgreSQL.
# Le nom et le mot de passe sont transmis comme variables psql (:"x" = identifiant protégé, :'x' = texte protégé) :
# les majuscules (ex. mbotaay_V1) sont conservées et les caractères spéciaux (@, ', $…) ne posent pas de problème.
set -eu

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
     -v app_user="$DB_APP_USER" -v app_password="$DB_APP_PASSWORD" -v db_name="$POSTGRES_DB" <<'SQL'
CREATE ROLE :"app_user" LOGIN PASSWORD :'app_password' NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;
GRANT CONNECT ON DATABASE :"db_name" TO :"app_user";
GRANT USAGE ON SCHEMA public TO :"app_user";
-- Indique aux migrations Flyway quel rôle recevoir les droits (sinon elles supposent « mbotaay_app »).
ALTER DATABASE :"db_name" SET app.db_role = :'app_user';
SQL
