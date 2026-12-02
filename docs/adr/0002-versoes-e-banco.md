# ADR-0002 — Versões da plataforma e papéis do banco

**Status:** aceito (Etapa 1)

## Versões
- **Java 21 LTS** (Temurin).
- **Spring Boot 3.5.16**: o requisito pede a linha 3.x. A 3.5 é a última versão 3.x; o Spring Initializr
  já oferece apenas 4.x. O suporte OSS gratuito da 3.5 terminou em 2026. A migração para 4.x está
  registrada como evolução futura e é a primeira recomendação antes de um deploy em produção.
- **PostgreSQL 16**, **Flyway 11**, **Hibernate 6.6** (versões gerenciadas pelo Spring Boot).

## Papéis do banco (menor privilégio)
| Papel | Uso | Privilégios |
|---|---|---|
| superusuário `postgres` | só o container, na inicialização | cria papéis, schema e extensões |
| `agendai_migrator` | Flyway | dono do schema `agendai` (DDL) |
| `agendai_app` | aplicação | SELECT/INSERT/UPDATE/DELETE via default privileges; **sem DELETE** em `appointments`; **somente INSERT** em `appointment_history` e `security_events`; timeouts de sessão |

O Hibernate roda com `ddl-auto: validate`: o schema é responsabilidade exclusiva das migrations.

## Datas e fuso horário
Instantes são `timestamptz` (UTC). Expedientes são `time` local + `day_of_week` (ISO, 1 = segunda),
interpretados no fuso IANA do negócio (`businesses.timezone`). A conversão acontece no backend com `ZonedDateTime`,
o que trata corretamente mudanças de horário de verão.
