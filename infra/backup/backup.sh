#!/usr/bin/env bash
# Backup do banco do AgendAI: dump compactado, criptografado (AES-256) e com hash.
#
# Uso:   BACKUP_PASSPHRASE_FILE=/caminho/senha.txt infra/backup/backup.sh [pasta-destino]
# Saída: agendai-AAAAmmdd-HHMMSS.dump.gpg e .sha256 na pasta (padrão: ./backups)
#
# A senha do backup fica em arquivo próprio (nunca na linha de comando nem no Git).
# Guarde os backups fora do servidor do banco, com acesso restrito.
set -euo pipefail

DEST="${1:-./backups}"
KEEP="${BACKUP_KEEP:-14}"
PASS_FILE="${BACKUP_PASSPHRASE_FILE:?defina BACKUP_PASSPHRASE_FILE (arquivo com a senha do backup)}"
DB="${DB_NAME:-agendai}"
SUPERUSER="${POSTGRES_SUPERUSER:-postgres}"
STAMP="$(date +%Y%m%d-%H%M%S)"
OUT="$DEST/agendai-$STAMP.dump.gpg"

[ -s "$PASS_FILE" ] || { echo "Arquivo de senha vazio ou inexistente: $PASS_FILE" >&2; exit 1; }
mkdir -p "$DEST"
umask 077

# Dump em formato custom (compactado, permite restauração seletiva). O dump não
# passa pelo disco sem criptografia: vai direto do pg_dump para o gpg.
docker compose exec -T postgres pg_dump -U "$SUPERUSER" -d "$DB" --format=custom --compress=9 \
  | gpg --batch --yes --quiet --symmetric --cipher-algo AES256 --pinentry-mode loopback \
        --passphrase-file "$PASS_FILE" --output "$OUT"

sha256sum "$OUT" > "$OUT.sha256"
echo "Backup criado: $OUT ($(du -h "$OUT" | cut -f1))"

# Retenção: mantém os $KEEP backups mais recentes.
ls -1t "$DEST"/agendai-*.dump.gpg 2>/dev/null | tail -n +"$((KEEP + 1))" | while read -r old; do
  rm -f "$old" "$old.sha256"
  echo "Removido backup antigo: $old"
done
