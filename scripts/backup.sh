#!/bin/sh
# Sauvegarde PostgreSQL compressée. Le fichier est privé, mais doit ensuite être chiffré
# et copié vers un stockage distinct pour une vraie reprise après sinistre.
set -eu
[ -f .env ] && . ./.env
: "${DB_OWNER_USER:?DB_OWNER_USER requis}"
: "${POSTGRES_DB:?POSTGRES_DB requis}"
umask 077
mkdir -p backups
OUT="backups/mbotaay-$(date +%Y%m%d-%H%M%S).dump"
TMP="$OUT.tmp"
trap 'rm -f "$TMP"' EXIT HUP INT TERM
docker compose exec -T db pg_dump -U "$DB_OWNER_USER" -d "$POSTGRES_DB" -Fc > "$TMP"
[ -s "$TMP" ] || { echo "La sauvegarde est vide." >&2; exit 1; }
mv "$TMP" "$OUT"
trap - EXIT HUP INT TERM
echo "Sauvegarde créée : $OUT"