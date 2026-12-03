# Backup e recuperação do banco

## O que é protegido

Todo o banco `agendai` (schema, dados, restrições, permissões e histórico de migrations). Segredos (`.env`) não
fazem parte do backup e devem ser guardados à parte, num cofre de senhas.

## Como funciona

`infra/backup/backup.sh`:

1. `pg_dump` em formato custom (compactado), executado dentro do contêiner do Postgres;
2. criptografia AES-256 com `gpg`, direto do `pg_dump` (o dump nunca fica sem criptografia no disco);
3. hash SHA-256 ao lado de cada arquivo, para detectar corrupção ou adulteração;
4. retenção dos 14 backups mais recentes (`BACKUP_KEEP`), com permissões restritas (`umask 077`).

A senha do backup fica num arquivo próprio (`BACKUP_PASSPHRASE_FILE`), nunca na linha de comando nem no Git.
Sem essa senha não há restauração: guarde-a num cofre de senhas, separada dos backups.

## Rotina recomendada

```bash
# Backup diário (cron do servidor, por exemplo às 3h)
0 3 * * * cd /opt/agendai && BACKUP_PASSPHRASE_FILE=/etc/agendai/backup.pass infra/backup/backup.sh /var/backups/agendai

# Teste de restauração semanal (num banco temporário; não toca no banco em uso)
0 4 * * 0 cd /opt/agendai && BACKUP_PASSPHRASE_FILE=/etc/agendai/backup.pass \
  infra/backup/restore-check.sh "$(ls -1t /var/backups/agendai/*.dump.gpg | head -1)"
```

Copie os backups para outro local (outra máquina ou armazenamento de objetos com versionamento e acesso
restrito). Um backup que fica só no mesmo servidor do banco se perde junto com ele.

## Teste de restauração

`infra/backup/restore-check.sh` confere o hash, restaura num banco temporário (`agendai_restore_check`) e
verifica a versão do schema, as contagens principais e a presença das restrições contra reservas
sobrepostas. O banco temporário é apagado no final.

Resultado do teste executado em 3 de dezembro de 2026 (ambiente de desenvolvimento):

```
1/4 Conferindo a integridade do arquivo
2/4 Criando banco temporário agendai_restore_check
3/4 Restaurando
4/4 Conferindo o conteúdo restaurado
versão do schema: 9
usuários: 7
negócios: 1
agendamentos: 139
restrição anti-sobreposição presente: 4
Restauração verificada com sucesso. O banco temporário será removido.
```

## Restauração real (desastre)

1. Pare o backend: `docker compose stop backend`.
2. Confira o arquivo: `sha256sum --check agendai-....dump.gpg.sha256`.
3. Recrie o banco vazio (como superusuário): `DROP DATABASE agendai; CREATE DATABASE agendai;`.
4. Restaure:
   `gpg --decrypt --passphrase-file senha.txt --batch --pinentry-mode loopback arquivo.dump.gpg | docker compose exec -T postgres pg_restore -U postgres -d agendai --exit-on-error`
5. Suba o backend: `docker compose up -d backend`. O Flyway valida o schema na inicialização.
6. Registre o incidente e o intervalo de dados perdidos (desde o último backup).

Objetivos de referência: perda máxima de 24 horas (RPO) com backup diário; para menos, use também
arquivamento contínuo do WAL ou backup gerenciado do provedor de nuvem.

## Criptografia em trânsito

No Docker Compose, o banco fica numa rede interna (`data`) e só o backend o acessa. Em produção, com o banco
em outra máquina ou serviço gerenciado, ative TLS no Postgres e use `sslmode=verify-full` na URL JDBC
(`DB_HOST` com certificado válido). A versão do driver (42.7.12) já inclui a correção da CVE-2026-54291, que
permitia rebaixar a autenticação SCRAM em conexões TLS.
