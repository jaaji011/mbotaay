#!/bin/sh
# Sauvegarde logique complète (format custom, compressé).
# Usage : ./scripts/backup.sh   (depuis la racine du projet, stack Docker démarrée)
set -eu
[ -f .env ] && . ./.env
mkdir -p backups
OUT="backups/mbotaay-$(date +%Y%m%d-%H%M%S).dump"
docker compose exec -T db pg_dump -U "$DB_OWNER_USER" -d "$POSTGRES_DB" -Fc > "$OUT"
echo "Sauvegarde créée : $OUT"
# TODO production : chiffrer (age/gpg) puis copier vers un stockage externe (S3, Backblaze...)
