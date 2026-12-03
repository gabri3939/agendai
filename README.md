# AgendAI

Plataforma de agendamento inteligente para pequenos negócios (barbearias, salões, clínicas e autônomos),
com assistente de IA que consulta a disponibilidade real e agenda por conversa.

> **Status:** Etapas 1 e 2 concluídas: fundação, banco, autenticação, sessões e perfil.
> O README completo (API, IA, exemplos) chega na Etapa 7.

## Stack

| Camada | Tecnologias |
|---|---|
| Backend | Java 21, Spring Boot 3.5, Spring Web, Data JPA/Hibernate, Spring Security, Bean Validation, Flyway, Springdoc OpenAPI |
| Banco | PostgreSQL 16 (`btree_gist`, `citext`) |
| Frontend | React 19, TypeScript, Vite, Tailwind CSS 4, React Router, TanStack Query, React Hook Form, Zod, Lucide |
| Testes | JUnit 5, Mockito, Testcontainers (Postgres real), Vitest, Testing Library |
| Infra | Docker Compose, Mailpit (e-mail de desenvolvimento) |

## Estrutura

```
agendai/
├── backend/          API Spring Boot (Maven Wrapper incluso)
├── frontend/         SPA React + Vite
├── infra/postgres/   script de criação dos papéis do banco (privilégio mínimo)
├── docs/             modelo de ameaças (STRIDE) e ADRs
├── docker-compose.yml
└── .env.example
```

## Pré-requisitos

- JDK 21
- Node.js 20+
- Docker Desktop (o daemon precisa estar rodando, inclusive para os testes do backend)

## Configuração

```bash
cp .env.example .env
# edite o .env e troque todos os valores "change-me" (use: openssl rand -base64 48)
```

As portas padrão são Postgres **5432** e API **8080**. Se já estiverem em uso, altere `DB_PORT` e `SERVER_PORT`
no `.env` e, no frontend, defina `VITE_DEV_API_TARGET` (ex.: `http://localhost:8081`).

## Execução local

```bash
# 1. Banco e e-mail
docker compose up -d

# 2. Backend: as migrations do Flyway rodam automaticamente na inicialização
cd backend
set -a && . ../.env && set +a        # carrega as variáveis (bash)
./mvnw spring-boot:run

# 3. Frontend
cd frontend
npm install
npm run dev                          # http://localhost:5173
```

- Health check: `GET http://localhost:8080/actuator/health`
- Swagger UI: `http://localhost:8080/swagger-ui.html`
- Mailpit: `http://localhost:8025`

## Migrations

Ficam em `backend/src/main/resources/db/migration` e são aplicadas pelo Flyway com o usuário `agendai_migrator`.
A aplicação conecta com `agendai_app`, que **não** executa DDL. Detalhes em [ADR-0002](docs/adr/0002-versoes-e-banco.md).

## Testes

```bash
cd backend && ./mvnw test      # sobe um PostgreSQL real via Testcontainers
cd frontend && npm test
```

## Autenticação (Etapa 2)

| Endpoint | Descrição |
|---|---|
| `GET /api/v1/auth/csrf` | Emite o cookie `XSRF-TOKEN`. Todo `POST/PUT/DELETE` deve enviar o header `X-XSRF-TOKEN` com o mesmo valor |
| `POST /api/v1/auth/register` | Cadastro. Resposta idêntica para e-mail novo ou existente; a conta é ativada pelo link enviado por e-mail |
| `POST /api/v1/auth/verify-email` | Confirma o e-mail (`{"token"}`) |
| `POST /api/v1/auth/resend-verification` | Reenvia o link de confirmação |
| `POST /api/v1/auth/login` | Login. Define os cookies HttpOnly `agendai_at` (15 min) e `agendai_rt` (7 dias, rotativo) |
| `POST /api/v1/auth/refresh` | Renova a sessão (rotação do refresh token, com detecção de reuso) |
| `POST /api/v1/auth/logout` · `logout-all` | Encerra a sessão atual ou todas |
| `POST /api/v1/auth/forgot-password` · `reset-password` | Recuperação de senha por token de uso único (30 min) |
| `GET/PUT /api/v1/me` | Perfil (nome e telefone) e vínculos com negócios |
| `POST /api/v1/me/password` | Troca de senha (exige a senha atual; encerra as outras sessões) |
| `GET /api/v1/me/sessions` · `DELETE /api/v1/me/sessions/{id}` | Dispositivos conectados |

Em desenvolvimento os e-mails (confirmação, redefinição) aparecem no Mailpit: `http://localhost:8025`.
Em produção, use `COOKIE_SECURE=true` (HTTPS obrigatório).

## Segurança

- [Modelo de ameaças (STRIDE)](docs/threat-model.md)
- [ADR-0001: prevenção de reservas sobrepostas](docs/adr/0001-prevencao-de-conflitos.md)
