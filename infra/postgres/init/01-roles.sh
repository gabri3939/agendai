#!/bin/bash
# Executado UMA vez, na criação do volume do PostgreSQL, como superusuário.
# Cria papéis com privilégio mínimo:
#   - agendai_migrator: dono do schema "agendai"; só o Flyway usa (DDL).
#   - agendai_app:      usado pela aplicação; somente DML, sem DDL.
set -euo pipefail

psql -v ON_ERROR_STOP=1 \
     --username "$POSTGRES_USER" \
     --dbname "$POSTGRES_DB" \
     -v migrator="$DB_MIGRATOR_USER" -v migrator_pw="$DB_MIGRATOR_PASSWORD" \
     -v app="$DB_APP_USER" -v app_pw="$DB_APP_PASSWORD" \
     -v db="$POSTGRES_DB" <<-'EOSQL'
  CREATE ROLE :"migrator" LOGIN PASSWORD :'migrator_pw'
    NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT NOREPLICATION NOBYPASSRLS;
  CREATE ROLE :"app" LOGIN PASSWORD :'app_pw'
    NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT NOREPLICATION NOBYPASSRLS
    CONNECTION LIMIT 50;

  -- Ninguém além dos papéis explícitos cria objetos ou conecta.
  REVOKE ALL ON DATABASE :"db" FROM PUBLIC;
  REVOKE CREATE ON SCHEMA public FROM PUBLIC;
  GRANT CONNECT ON DATABASE :"db" TO :"migrator", :"app";

  CREATE SCHEMA agendai AUTHORIZATION :"migrator";
  GRANT USAGE ON SCHEMA agendai TO :"app";

  -- Extensões exigem superusuário em algumas versões; criamos aqui, no
  -- próprio schema da aplicação (o Flyway restringe o search_path a ele).
  CREATE EXTENSION IF NOT EXISTS citext     WITH SCHEMA agendai;
  CREATE EXTENSION IF NOT EXISTS btree_gist WITH SCHEMA agendai;

  -- Toda tabela/sequência criada pelo migrator concede apenas DML ao app.
  ALTER DEFAULT PRIVILEGES FOR ROLE :"migrator" IN SCHEMA agendai
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO :"app";
  ALTER DEFAULT PRIVILEGES FOR ROLE :"migrator" IN SCHEMA agendai
    GRANT USAGE, SELECT ON SEQUENCES TO :"app";

  ALTER ROLE :"migrator" SET search_path = agendai, public;
  ALTER ROLE :"app"      SET search_path = agendai, public;
  -- Evita consultas travadas indefinidamente.
  ALTER ROLE :"app" SET statement_timeout = '15s';
  ALTER ROLE :"app" SET lock_timeout = '5s';
  ALTER ROLE :"app" SET idle_in_transaction_session_timeout = '60s';
EOSQL
