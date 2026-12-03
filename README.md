# AgendAI

Plataforma de agendamento inteligente para pequenos negócios (barbearias, salões, clínicas e autônomos),
com assistente de IA que consulta a disponibilidade real e agenda por conversa.

> **Status:** Etapas 1 a 6 concluídas: agendamento completo, frontend responsivo e assistente de IA.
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

## Negócios, profissionais e serviços (Etapa 3)

Qualquer usuário pode criar um negócio e se torna **ADMIN** dele. Os papéis são **por negócio**:
a mesma pessoa pode ser cliente em um lugar e profissional em outro.

| Endpoint | Quem pode |
|---|---|
| `POST /api/v1/businesses` | qualquer usuário autenticado (máx. 5 negócios) |
| `GET/PUT /api/v1/businesses/{id}` · `/settings` · `/working-hours` | leitura: membros · escrita: ADMIN |
| `GET/POST /businesses/{id}/services` · `PUT /services/{sid}` | leitura: membros · escrita (preço, duração): ADMIN |
| `GET/POST /businesses/{id}/professionals` | leitura: membros · criação: ADMIN |
| `PUT /professionals/{pid}` · `/working-hours` · `/services` | ADMIN ou o próprio profissional |
| `GET /businesses/{id}/members` · `DELETE /members/{userId}` | ADMIN (o último admin não pode sair) |
| `GET/POST /businesses/{id}/invitations` · `DELETE /invitations/{iid}` | ADMIN |
| `POST /api/v1/invitations/accept` | a conta cujo e-mail foi convidado |
| `GET /api/v1/public/businesses?q=&city=&category=&page=&size=` | público (somente negócios ativos) |
| `GET /api/v1/public/businesses/{slug}` | público: horários, serviços e profissionais ativos |

Profissionais e administradores entram no negócio por **convite por e-mail**, que não revela
se o e-mail já tem conta. Detalhes do isolamento entre negócios: [ADR-0003](docs/adr/0003-isolamento-multi-tenant.md).

## Agendamento (Etapa 4)

| Endpoint | Descrição |
|---|---|
| `GET /api/v1/public/businesses/{slug}/availability?serviceId=&date=&professionalId=` | Horários livres no dia (sem profissional = todos os aptos) |
| `GET /api/v1/public/businesses/{slug}/availability/next?serviceId=&from=&limit=` | Próximos horários livres (até 10, em até 31 dias) |
| `POST /api/v1/appointments` + header `Idempotency-Key` | Reserva. `409 SLOT_UNAVAILABLE` traz `alternatives` reais |
| `GET /api/v1/me/appointments?scope=upcoming\|past` | Meus agendamentos |
| `GET /api/v1/appointments/{id}` | Detalhe e histórico (cliente dono ou equipe) |
| `POST /api/v1/appointments/{id}/cancel` · `/reschedule` | Cancelar/remarcar (cliente até o prazo do negócio; equipe até o início) |
| `GET /api/v1/businesses/{id}/agenda?from=&to=&professionalId=` | Agenda da equipe (ADMIN: todos; profissional: a própria) |
| `POST /businesses/{id}/professionals/{pid}/blocks` · `DELETE /businesses/{id}/blocks/{bid}` | Bloqueios de agenda |
| `POST /businesses/{id}/appointments/{aid}/outcome` | Registrar `COMPLETED` ou `NO_SHOW` |

A disponibilidade considera funcionamento, expediente e intervalos, duração + intervalo do serviço,
bloqueios, reservas existentes, antecedência mínima e máxima e o fuso do negócio. Os horários são
devolvidos no fuso do negócio (ex.: `2026-12-09T10:00:00-03:00`).

Prevenção de reservas duplicadas, inclusive concorrentes: [ADR-0001](docs/adr/0001-prevencao-de-conflitos.md).

```bash
# exemplo: reservar
curl -X POST http://localhost:8080/api/v1/appointments \
  -H "Content-Type: application/json" -H "X-XSRF-TOKEN: <cookie XSRF-TOKEN>" \
  -H "Idempotency-Key: 6f1c2a9e-reserva-01" -b cookies.txt \
  -d '{"businessId":"…","serviceId":"…","startsAt":"2026-12-09T10:00:00-03:00"}'
```

## Frontend (Etapa 5)

React + TypeScript + Vite + Tailwind CSS 4, com tema claro/escuro e layout mobile-first.

| Rota | Tela |
|---|---|
| `/` | Landing page (com demonstração do assistente) |
| `/explorar` · `/n/{slug}` | Busca de negócios e página pública com o fluxo de agendamento |
| `/entrar` · `/cadastro` · `/verificar-email` · `/esqueci-senha` · `/redefinir-senha` · `/convite` | Autenticação |
| `/app/agendamentos` · `/app/perfil` | Área do cliente (cancelar, remarcar, sessões) |
| `/app/negocios/{id}/agenda\|servicos\|profissionais\|equipe\|configuracoes` | Gestão do negócio |

- Celular: navegação inferior, diálogos em formato de *bottom sheet*, agenda em lista, faixas de data roláveis.
- Desktop: barra lateral, agenda em linha do tempo por profissional (dia) e grade semanal.
- Acessibilidade: rótulos ligados aos campos, mensagens de erro com `role="alert"`, avisos com `aria-live`,
  foco visível, navegação por teclado, "pular para o conteúdo" e respeito a `prefers-reduced-motion`.
- O estado do agendamento fica na URL (`?servico=&profissional=&data=&horario=`): sobrevive ao login e pode ser compartilhado.

```bash
cd frontend
npm run dev        # http://localhost:5173 (proxy de /api para VITE_DEV_API_TARGET, padrão :8081)
npm test           # Vitest + Testing Library
npm run build
```

## Assistente de IA (Etapa 6)

O cliente pode agendar conversando ("quero um corte amanhã depois das 15h"), e o administrador pode
perguntar sobre os dados do negócio ("quais serviços tiveram maior procura neste mês?").

**Como configurar:**

1. Crie uma chave em https://platform.claude.com (Console da Anthropic).
2. No `.env`, defina `ANTHROPIC_API_KEY=...` e reinicie o backend. A chave fica só no servidor.
3. Opcional: `AI_MODEL` (padrão `claude-opus-5-5`), `AI_EFFORT` (padrão `medium`),
   `AI_MONTHLY_TOKEN_BUDGET_PER_BUSINESS`, `AI_RATE_LIMIT_PER_MINUTE`.

Sem chave, tudo funciona, e o assistente exibe "Assistente indisponível".

**Garantias:** a IA consulta apenas ferramentas do backend; nunca agenda ou cancela sozinha, porque o
cliente confirma num cartão com dados do servidor; e a análise usa consultas fixas, sem SQL livre.
Detalhes: [ADR-0004](docs/adr/0004-assistente-de-ia.md).

| Endpoint | Descrição |
|---|---|
| `GET /api/v1/assistant/status` | IA configurada? |
| `POST /api/v1/assistant/conversations` | `{businessId, kind: CUSTOMER\|ANALYTICS}` (análise: só ADMIN) |
| `POST /api/v1/assistant/conversations/{id}/messages` | Envia mensagem; devolve resposta, ações pendentes e horários sugeridos |
| `POST /api/v1/assistant/conversations/{id}/actions/{actionId}/confirm` · `/reject` | Confirma ou recusa a proposta |

```bash
# teste contra a API real (consome tokens; só roda com a chave definida)
cd backend && ./mvnw test -Dtest=LiveAnthropicIT -Dai.live=true
```

## Segurança

- [Modelo de ameaças (STRIDE)](docs/threat-model.md)
- [ADR-0001: prevenção de reservas sobrepostas](docs/adr/0001-prevencao-de-conflitos.md)
