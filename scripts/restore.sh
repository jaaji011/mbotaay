#!/bin/sh
# Restauration destructive avec validation préalable de l’archive.
set -eu
[ "$#" -eq 1 ] || { echo "Usage: $0 <fichier.dump>" >&2; exit 1; }
[ -f .env ] && . ./.env
: "${DB_OWNER_USER:?DB_OWNER_USER requis}"
: "${POSTGRES_DB:?POSTGRES_DB requis}"
FILE=$1
[ -f "$FILE" ] && [ -s "$FILE" ] || { echo "Fichier absent ou vide." >&2; exit 1; }
docker compose exec -T db pg_restore --list < "$FILE" >/dev/null
printf "Cette opération ÉCRASE la base '%s'. Taper OUI pour continuer : " "$POSTGRES_DB"
read -r CONFIRM
[ "$CONFIRM" = "OUI" ] || { echo "Annulé."; exit 1; }
restart_backend() {
  docker compose start backend >/dev/null 2>&1 || true
}
docker compose stop backend
trap restart_backend EXIT HUP INT TERM
docker compose exec -T db pg_restore -U "$DB_OWNER_USER" -d "$POSTGRES_DB" --clean --if-exists --no-owner < "$FILE"
docker compose start backend
trap - EXIT HUP INT TERM
echo "Restauration terminée. Vérifiez les soldes avec le rapport de contrôle du grand livre."