#!/usr/bin/env bash
# Teste de restauração: restaura um backup num banco TEMPORÁRIO e confere o
# conteúdo. Não toca no banco em uso. Rode periodicamente: backup que nunca
# foi restaurado não é backup confiável.
#
# Uso: BACKUP_PASSPHRASE_FILE=/caminho/senha.txt infra/backup/restore-check.sh backups/agendai-....dump.gpg
set -euo pipefail

FILE="${1:?informe o arquivo .dump.gpg}"
PASS_FILE="${BACKUP_PASSPHRASE_FILE:?defina BACKUP_PASSPHRASE_FILE}"
SUPERUSER="${POSTGRES_SUPERUSER:-postgres}"
CHECK_DB="agendai_restore_check"
psql_su() { docker compose exec -T postgres psql -U "$SUPERUSER" -v ON_ERROR_STOP=1 -qtA "$@"; }

echo "1/4 Conferindo a integridade do arquivo"
sha256sum --check --quiet "$FILE.sha256"

echo "2/4 Criando banco temporário $CHECK_DB"
psql_su -d postgres -c "DROP DATABASE IF EXISTS $CHECK_DB"
psql_su -d postgres -c "CREATE DATABASE $CHECK_DB"
trap 'psql_su -d postgres -c "DROP DATABASE IF EXISTS $CHECK_DB" >/dev/null' EXIT

echo "3/4 Restaurando"
gpg --batch --quiet --decrypt --pinentry-mode loopback --passphrase-file "$PASS_FILE" "$FILE" \
  | docker compose exec -T postgres pg_restore -U "$SUPERUSER" -d "$CHECK_DB" --exit-on-error

echo "4/4 Conferindo o conteúdo restaurado"
psql_su -d "$CHECK_DB" -c "SELECT 'versão do schema: ' || max(version) FROM agendai.flyway_schema_history WHERE success"
psql_su -d "$CHECK_DB" -c "SELECT 'usuários: ' || count(*) FROM agendai.users"
psql_su -d "$CHECK_DB" -c "SELECT 'negócios: ' || count(*) FROM agendai.businesses"
psql_su -d "$CHECK_DB" -c "SELECT 'agendamentos: ' || count(*) FROM agendai.appointments"
psql_su -d "$CHECK_DB" -c "SELECT 'restrição anti-sobreposição presente: ' || count(*) FROM pg_constraint WHERE contype = 'x'"
echo "Restauração verificada com sucesso. O banco temporário será removido."
