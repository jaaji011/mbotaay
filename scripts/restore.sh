#!/bin/sh
# Restauration d'une sauvegarde. ATTENTION : remplace le contenu actuel de la base.
# Usage : ./scripts/restore.sh backups/mbotaay-AAAAMMJJ-HHMMSS.dump
set -eu
[ $# -eq 1 ] || { echo "Usage: $0 <fichier.dump>"; exit 1; }
[ -f .env ] && . ./.env
printf "Cette opération ÉCRASE la base '%s'. Taper OUI pour continuer : " "$POSTGRES_DB"
read -r CONFIRM
[ "$CONFIRM" = "OUI" ] || { echo "Annulé."; exit 1; }
docker compose stop backend
docker compose exec -T db pg_restore -U "$DB_OWNER_USER" -d "$POSTGRES_DB" --clean --if-exists --no-owner < "$1"
docker compose start backend
echo "Restauration terminée. Vérifiez les soldes avec le rapport de contrôle du grand livre."
