<div align="center">

# AgendAI

**Agendamento inteligente para pequenos negócios**

Barbearias, salões, clínicas e profissionais autônomos. O cliente agenda pelo site ou **conversando com um
assistente de IA** que consulta a disponibilidade real; o negócio gerencia serviços, equipe, agenda e indicadores.

[![CI](https://github.com/gabri3939/agendai/actions/workflows/ci.yml/badge.svg)](https://github.com/gabri3939/agendai/actions/workflows/ci.yml)
![Java 21](https://img.shields.io/badge/Java-21-orange?logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.5-6DB33F?logo=springboot&logoColor=white)
![React](https://img.shields.io/badge/React-19-61DAFB?logo=react&logoColor=black)
![TypeScript](https://img.shields.io/badge/TypeScript-strict-3178C6?logo=typescript&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-4169E1?logo=postgresql&logoColor=white)
![Docker](https://img.shields.io/badge/Docker-Compose-2496ED?logo=docker&logoColor=white)
![LGPD](https://img.shields.io/badge/LGPD-direitos%20do%20titular-2a55c4)
![WCAG](https://img.shields.io/badge/WCAG%202.2-AA%20(axe%3A%200%20viola%C3%A7%C3%B5es)-7c3aed)

<img src="docs/screenshots/landing-light.png" alt="Página inicial do AgendAI" width="100%">

</div>

Projeto full-stack completo, feito com foco em **consistência de dados, segurança e experiência do usuário**:
nenhuma reserva sobreposta mesmo com acessos simultâneos, isolamento total entre negócios, IA que só propõe
ações e nunca agenda sem a confirmação do cliente, LGPD e acessibilidade com VLibras.

---

## Telas

### Assistente de IA

| Cliente agendando por conversa | Administradora analisando os dados |
|---|---|
| ![Assistente de agendamento propondo um horário real, com cartão de confirmação](docs/screenshots/ai-chat-booking.png) | ![Análise inteligente respondendo com dados reais do negócio](docs/screenshots/ai-analytics.png) |

O cartão de confirmação é montado pelo servidor com os dados reais (serviço, data, profissional e valor). O
modelo de linguagem só propõe; nada é agendado sem o clique do cliente.

### Painel do negócio

| Tema claro | Tema escuro |
|---|---|
| ![Painel com indicadores e gráficos](docs/screenshots/dashboard-light.png) | ![Painel no tema escuro](docs/screenshots/dashboard-dark.png) |

### Agenda

| Semana (administradora) | Dia (profissional) |
|---|---|
| ![Agenda semanal](docs/screenshots/agenda-week.png) | ![Agenda diária da profissional](docs/screenshots/agenda-day-professional.png) |

### Cliente

| Explorar negócios | Agendar horário | Meus agendamentos |
|---|---|---|
| ![Explorar](docs/screenshots/explore.png) | ![Agendamento em etapas](docs/screenshots/booking.png) | ![Meus agendamentos](docs/screenshots/my-appointments.png) |

### Gestão

| Serviços | Profissionais | Equipe | Configurações |
|---|---|---|---|
| ![Serviços](docs/screenshots/services.png) | ![Profissionais](docs/screenshots/professionals.png) | ![Equipe e convites](docs/screenshots/team.png) | ![Configurações](docs/screenshots/settings.png) |

### Privacidade e acessibilidade

| Privacidade e meus dados | Política de Privacidade | Cookies e VLibras | Contato |
|---|---|---|---|
| ![Central de privacidade](docs/screenshots/privacy-center.png) | ![Política de Privacidade](docs/screenshots/privacy-policy.png) | ![Preferências de cookies](docs/screenshots/cookies-preferences.png) | ![Contato](docs/screenshots/contact.png) |

### Celular

| Início | Negócio | Painel | Agenda | Agendamentos (escuro) |
|---|---|---|---|---|
| ![Início no celular](docs/screenshots/mobile-landing.png) | ![Página do negócio no celular](docs/screenshots/mobile-business.png) | ![Painel no celular](docs/screenshots/mobile-dashboard.png) | ![Agenda no celular](docs/screenshots/mobile-agenda.png) | ![Agendamentos no tema escuro](docs/screenshots/mobile-appointments-dark.png) |

<details>
<summary>Página inicial no tema escuro</summary>

![Página inicial no tema escuro](docs/screenshots/landing-dark.png)

</details>

---

## Sumário

- [Telas](#telas)
- [Contas de demonstração](#contas-de-demonstração)
- [Funcionalidades](#funcionalidades)
- [Tecnologias](#tecnologias)
- [Arquitetura](#arquitetura)
- [Como executar](#como-executar)
- [Variáveis de ambiente](#variáveis-de-ambiente)
- [Banco de dados e migrations](#banco-de-dados-e-migrations)
- [Testes](#testes)
- [Assistente de IA: configuração](#assistente-de-ia-configuração)
- [API REST: exemplos](#api-rest-exemplos)
- [Segurança](#segurança)
- [Privacidade (LGPD) e acessibilidade](#privacidade-lgpd-e-acessibilidade)
- [Decisões e limitações](#decisões-e-limitações)

---

## Funcionalidades

**Clientes**
- Cadastro com confirmação de e-mail, login, recuperação de senha, perfil e dispositivos conectados.
- Busca de negócios e página pública com serviços, equipe e horários.
- Agendamento em etapas: serviço → profissional (ou "primeiro disponível") → data → horário → confirmação.
- Meus agendamentos: cancelar e remarcar dentro do prazo definido pelo negócio.
- **Assistente de IA**: "quero um corte amanhã depois das 15h". Consulta horários reais, propõe e só agenda
  depois que o cliente **confirma** num cartão.

**Profissionais**
- Perfil, expediente com intervalos, serviços oferecidos.
- Agenda diária (linha do tempo) e semanal, bloqueios de agenda, registro de "concluído" ou "não compareceu".

**Administradores**
- Dados do negócio, horário de funcionamento, regras (antecedência mínima e máxima, prazo de cancelamento,
  intervalo entre horários).
- Serviços (preço, duração, intervalo após o atendimento), profissionais e equipe por convite.
- **Dashboard**: agendamentos, confirmados, cancelamentos, faturamento estimado, taxa de ocupação, evolução
  diária, serviços mais procurados, horários e dias de maior demanda, com comparação ao período anterior.
- **Análise com IA**: "quais serviços tiveram maior procura neste mês?", respondida com os dados reais.

**Privacidade, documentos legais e acessibilidade**
- Política de Privacidade, Termos de Uso, Política de Cookies e página de Acessibilidade, com links no rodapé.
- Aceite dos termos no cadastro (data e versão registradas).
- Direitos do titular (LGPD): baixar uma cópia dos dados (JSON), corrigir o perfil, excluir a conta (com
  anonimização) e abrir pedidos pelo canal de contato.
- Aviso e preferências de cookies; widget oficial do **VLibras** (Libras) na lateral direita.

**Garantias de consistência**
- Nenhuma reserva sobreposta, **mesmo com requisições simultâneas** (testado com threads concorrentes).
- Preço, duração e status nunca vêm do cliente; reenvios não duplicam reservas (idempotência).

---

## Tecnologias

| Camada | Tecnologias |
|---|---|
| Backend | Java 21, Spring Boot 3.5, Spring Web, Spring Data JPA / Hibernate, Spring Security (JWT via OAuth2 Resource Server), Bean Validation, Flyway, Springdoc OpenAPI, Bucket4j, SDK oficial da Anthropic |
| Banco | PostgreSQL 16 (`btree_gist`, `citext`, restrições de exclusão) |
| Frontend | React 19, TypeScript, Vite, Tailwind CSS 4, React Router, TanStack Query, React Hook Form, Zod, Lucide |
| Testes | JUnit 5, Mockito, Testcontainers (PostgreSQL real), Spring MockMvc, Vitest, Testing Library |
| Infra | Docker, Docker Compose, Nginx (sem root), Mailpit (e-mail de desenvolvimento), GitHub Actions |

---

## Arquitetura

```
 Navegador (React SPA)
      │  mesma origem (cookies HttpOnly + CSRF)
      ▼
 ┌──────────────────────────┐
 │ Nginx (frontend)         │  arquivos estáticos, CSP e cabeçalhos de segurança,
 │                          │  limite de taxa, proxy de /api
 └─────────────┬────────────┘
               ▼  rede interna do Docker (o backend não publica porta)
 ┌──────────────────────────────────────────────────────────────┐
 │ Spring Boot (monólito modular)                                │
 │  security → controllers → services → repositories             │
 │  ├─ auth / user          sessões, JWT, recuperação de senha   │
 │  ├─ business / catalog   negócios, equipe, serviços, horários │
 │  ├─ scheduling           disponibilidade, reservas, agenda    │
 │  ├─ analytics            indicadores (consultas fixas)        │
 │  └─ ai                   provedor de IA, ferramentas, ações   │
 └─────────────┬──────────────────────────────┬─────────────────┘
               ▼                              ▼
     PostgreSQL 16                    API da Anthropic (Claude)
     (usuário só com DML)             SMTP (Mailpit em desenvolvimento)
```

Estrutura de pastas:

```
agendai/
├── backend/                  API (com.agendai.{auth,user,business,catalog,scheduling,analytics,ai,security,common,config})
│   └── src/main/resources/db/migration   migrations Flyway V1 a V9
├── frontend/                 SPA (src/{app,api,components,features,lib}) + nginx/
├── infra/postgres/init/      criação dos papéis do banco (privilégio mínimo)
├── infra/dev/                contas e dados de demonstração (desenvolvimento)
├── infra/backup/             backup criptografado e teste de restauração
├── docs/                     modelo de ameaças, controles de segurança, ADRs
├── .github/workflows/ci.yml  testes do backend, frontend e build das imagens
├── docker-compose.yml
└── .env.example
```

Decisões detalhadas em [`docs/adr/`](docs/adr): prevenção de conflitos (0001), versões e papéis do banco (0002),
isolamento entre negócios (0003) e assistente de IA (0004).

---

## Como executar

### Pré-requisitos

- **Docker Desktop** (com o daemon rodando)
- Para desenvolver fora do Docker: **JDK 21** e **Node.js 20+**

### 1. Configurar o ambiente

```bash
cp .env.example .env
# Troque TODOS os valores "change-me". Para gerar segredos fortes:
#   openssl rand -base64 48
```

### 2a. Rodar tudo com Docker (recomendado)

```bash
docker compose up -d --build
```

- Aplicação: **http://localhost:8088** (porta definida por `WEB_PORT`)
- E-mails de confirmação e redefinição de senha: **http://localhost:8025** (Mailpit)

As migrations rodam automaticamente quando o backend inicia.

### Contas de demonstração

Com o stack no ar, um comando cria um negócio completo pela própria API (Barbearia Navalha de Ouro, com
serviços, equipe, horários, agendamentos futuros e 30 dias de histórico para o painel):

```bash
python infra/dev/demo_accounts.py
```

| Perfil | E-mail | O que dá para ver |
|---|---|---|
| Administradora | `admin@exemplo.com` | Painel, agenda, serviços, equipe, configurações e análise com IA |
| Profissional | `profissional@exemplo.com` | A própria agenda e o próprio perfil |
| Cliente | `cliente@exemplo.com` | Agendar (pelo site ou pela IA), meus agendamentos, privacidade |

A senha das três contas está no início de `infra/dev/demo_accounts.py` (variável `PASSWORD`, ou defina
`DEMO_PASSWORD`). São credenciais públicas de **desenvolvimento local**: nunca crie essas contas em produção.

Para carregar só o histórico em um negócio seu:
`docker compose exec -T postgres psql -U postgres -d agendai -v slug=SEU-SLUG -f - < infra/dev/demo-data.sql`

### 2b. Desenvolvimento (backend e frontend fora do Docker)

```bash
docker compose up -d postgres mailpit       # só a infraestrutura

cd backend
set -a && . ../.env && set +a               # carrega as variáveis (bash/Git Bash)
./mvnw spring-boot:run                       # API em http://localhost:${SERVER_PORT}

cd frontend
npm install
npm run dev                                  # http://localhost:5173 (proxy de /api)
```

Em desenvolvimento ficam disponíveis o Swagger (`http://localhost:${SERVER_PORT}/swagger-ui.html`) e o
health check (`/actuator/health`). Pelo Nginx do Docker eles **não** são expostos.

Se a API não estiver na porta 8081, defina `VITE_DEV_API_TARGET` (ex.: `http://localhost:8080`) antes do `npm run dev`.

---

## Variáveis de ambiente

Todas estão documentadas em [`.env.example`](.env.example). Principais:

| Variável | Uso |
|---|---|
| `POSTGRES_SUPERUSER_PASSWORD` | Usada só na criação do banco; a aplicação nunca a utiliza |
| `DB_MIGRATOR_USER/PASSWORD` | Dono do schema: o Flyway aplica as migrations com ele |
| `DB_APP_USER/PASSWORD` | Usuário da aplicação: somente leitura e escrita de dados, sem DDL |
| `DB_PORT`, `SERVER_PORT`, `WEB_PORT` | Portas locais (banco, API em desenvolvimento, site no Docker) |
| `JWT_SECRET` | Chave HMAC (mín. 256 bits, Base64) dos tokens de acesso |
| `COOKIE_SECURE` | `true` com HTTPS; `false` só para acessar por HTTP fora de `localhost` |
| `APP_PUBLIC_URL` / `WEB_PUBLIC_URL` | URL do site usada nos links de e-mail e na lista de origens do CORS |
| `APP_CONTACT_EMAIL` | Caixa que recebe o canal de contato e os pedidos LGPD |
| `APP_SECURITY_ALERT_EMAIL` | Destino dos alertas de comportamento suspeito |
| `VITE_LEGAL_CONTROLLER` | Razão social e CNPJ do controlador, exibidos nas políticas (usado no build do frontend) |
| `MAIL_*` | Servidor SMTP (Mailpit em desenvolvimento) |
| `ANTHROPIC_API_KEY`, `AI_*` | Assistente de IA (ver abaixo) |

Nunca versione o `.env`: ele está no `.gitignore`.

---

## Banco de dados e migrations

As migrations ficam em `backend/src/main/resources/db/migration` e são aplicadas pelo **Flyway** na
inicialização, com o usuário `DB_MIGRATOR_USER`:

| Versão | Conteúdo |
|---|---|
| V1 | Usuários |
| V2 | Negócios, membros, configurações, horários, profissionais, serviços (FKs compostas por negócio) |
| V3 | Bloqueios, agendamentos (**restrição de exclusão** contra sobreposição) e histórico imutável |
| V4 | Refresh tokens, recuperação de senha, idempotência, eventos de segurança |
| V5 | Conversas e ações pendentes do assistente, consumo de IA |
| V6 | Verificação de e-mail e duração máxima da sessão |
| V7 | Convites de equipe |
| V8 | Eventos do assistente e trava de conversa |

Os papéis do banco (`infra/postgres/init/01-roles.sh`) são criados quando o volume do Postgres é criado pela
primeira vez. Para recriar o banco do zero: `docker compose down -v`. **Isso apaga os dados.**

---

## Testes

```bash
cd backend && ./mvnw test     # 187 testes, 2 opcionais (Testcontainers sobe um PostgreSQL real; precisa do Docker)
cd frontend && npm test       # 41 testes
```

Destaques:
- **Concorrência real** (`BookingConcurrencyIT`): 2 e 12 clientes no mesmo horário, sobreposição parcial,
  "primeiro disponível" e mesma chave de idempotência em paralelo. O teste exige exatamente uma reserva e
  nenhuma sobreposição no banco.
- **Isolamento entre negócios** (`TenantIsolationIT`): acesso a dados de outro negócio (BOLA/BFLA),
  ids cruzados, campos extras no corpo e remoção de membro.
- **Segurança de sessão** (`AuthFlowIT`, `JwtValidationIT`, `RateLimitIT`): reuso de refresh token, JWT
  forjado (`alg: none`, chave, emissor, audiência), CSRF, bloqueio de conta e limites de requisição.
- **Assistente** (`AssistantIT`): ferramentas e banco reais com um modelo roteirizado que tenta ações indevidas.
- **Banco** (`DatabaseSchemaIT`): restrições, privilégio mínimo e histórico somente inserção.

O CI (`.github/workflows/ci.yml`) roda tudo isso e constrói as imagens Docker a cada push.

---

## Assistente de IA: configuração

Há dois provedores, escolhidos por `AI_PROVIDER`. As regras de segurança (ferramentas que só propõem,
confirmação explícita, validação de argumentos e limites) são as mesmas nos dois.

### Opção gratuita: Ollama (local)

O modelo roda na sua máquina, sem custo e sem enviar dados para fora. Requer cerca de 5 GB de disco e
8 GB de RAM; com GPU NVIDIA fica bem mais rápido.

1. Instale o Ollama: https://ollama.com/download (no Windows: `winget install Ollama.Ollama`).
2. Baixe um modelo com suporte a ferramentas: `ollama pull qwen3:8b` (cerca de 5 GB).
3. No `.env`: `AI_PROVIDER=ollama` e `AI_TIMEOUT_SECONDS=180`.
4. Reinicie o backend (`docker compose up -d backend`).

| Variável | Padrão | Descrição |
|---|---|---|
| `AI_OLLAMA_MODEL` | `qwen3:8b` | Modelo local. Testado com `qwen3:8b`; o `qwen2.5:7b` é mais leve, mas erra a ordem das ferramentas |
| `AI_OLLAMA_THINK` | `false` | Raciocínio do modelo: `true` erra menos, mas fica bem mais lento |
| `AI_OLLAMA_URL` | `http://localhost:11434` | Endereço do Ollama (backend fora do Docker) |
| `DOCKER_AI_OLLAMA_URL` | `http://host.docker.internal:11434` | Endereço do Ollama visto do contêiner |
| `AI_OLLAMA_CONTEXT_SIZE` | `16384` | Janela de contexto; reduza se faltar memória de vídeo |

Numa RTX 3050 (6 GB), cada resposta leva cerca de 40 s; a primeira demora mais, porque o modelo é carregado.
Modelos locais pequenos são mais lentos e erram mais que o Claude (por exemplo, ao escolher ferramentas).
Os erros não viram ações: argumentos inválidos voltam ao modelo como erro, e nada é agendado sem o clique
do usuário.

### Opção paga: Claude (Anthropic)

1. Crie uma chave de API no Console da Anthropic (https://platform.claude.com); a API é cobrada por uso.
2. No `.env`: `AI_PROVIDER=anthropic` e `ANTHROPIC_API_KEY=...`
3. Reinicie o backend (`docker compose up -d backend` ou reinicie o `mvnw`).

| Variável | Padrão | Descrição |
|---|---|---|
| `AI_MODEL` | `claude-opus-5-5` | Modelo (ex.: `claude-sonnet-5-5` para reduzir custo) |
| `AI_EFFORT` | `medium` | Profundidade de raciocínio: `low` · `medium` · `high` · `xhigh` · `max` |
| `AI_REFUSAL_FALLBACK` | `true` | Em recusas de segurança, a API tenta outro modelo |
| `AI_MONTHLY_TOKEN_BUDGET_PER_BUSINESS` | `2000000` | Teto mensal de tokens por negócio |
| `AI_RATE_LIMIT_PER_MINUTE` | `10` | Mensagens por minuto por usuário |

Com `anthropic` e sem chave, tudo funciona, e o assistente mostra "Assistente indisponível". Para testar contra a API real
(consome tokens): `cd backend && ./mvnw test -Dtest=LiveAnthropicIT -Dai.live=true`.

Como funciona: [ADR-0004](docs/adr/0004-assistente-de-ia.md). A IA só usa ferramentas do backend, não recebe
identidade nem negócio como argumento, e **nunca agenda ou cancela sozinha**: ela propõe, e o cliente
confirma num cartão montado com dados do servidor.

---

## API REST: exemplos

Documentação interativa (em desenvolvimento): `http://localhost:${SERVER_PORT}/swagger-ui.html`.

A API usa **cookies HttpOnly** para a sessão e **CSRF por double-submit**: obtenha o cookie `XSRF-TOKEN` e envie
o mesmo valor no header `X-XSRF-TOKEN` em todo `POST/PUT/DELETE`.

```bash
API=http://localhost:8088/api/v1
JAR=cookies.txt
xsrf() { grep XSRF-TOKEN $JAR | awk '{print $7}'; }

# CSRF + login
curl -s -c $JAR -b $JAR $API/auth/csrf > /dev/null
curl -s -c $JAR -b $JAR -H "X-XSRF-TOKEN: $(xsrf)" -H 'Content-Type: application/json' \
     -d '{"email":"voce@exemplo.com","password":"sua-senha-forte"}' $API/auth/login

# Horários livres (público)
curl -s "$API/public/businesses/barbearia-do-centro/availability?serviceId=<id>&date=2026-12-10"

# Reservar (Idempotency-Key obrigatório; 409 SLOT_UNAVAILABLE traz alternativas reais)
curl -s -c $JAR -b $JAR -H "X-XSRF-TOKEN: $(xsrf)" -H 'Content-Type: application/json' \
     -H "Idempotency-Key: $(uuidgen)" \
     -d '{"businessId":"<id>","serviceId":"<id>","startsAt":"2026-12-10T10:00:00-03:00"}' $API/appointments

# Meus agendamentos e cancelamento
curl -s -c $JAR -b $JAR "$API/me/appointments?scope=upcoming"
curl -s -c $JAR -b $JAR -X POST -H "X-XSRF-TOKEN: $(xsrf)" $API/appointments/<id>/cancel

# Dashboard (ADMIN)
curl -s -c $JAR -b $JAR "$API/businesses/<id>/dashboard?from=2026-11-01&to=2026-11-30"
```

| Grupo | Endpoints principais |
|---|---|
| Autenticação | `/auth/{csrf,register,verify-email,resend-verification,login,refresh,logout,logout-all,forgot-password,reset-password}` |
| Conta | `GET/PUT /me`, `POST /me/password`, `GET /me/sessions`, `DELETE /me/sessions/{id}`, `GET /me/appointments` |
| Vitrine pública | `GET /public/businesses`, `GET /public/businesses/{slug}`, `.../availability`, `.../availability/next` |
| Negócios | `POST /businesses`, `GET/PUT /businesses/{id}`, `/settings`, `/working-hours`, `/members`, `/invitations`, `POST /invitations/accept` |
| Catálogo | `/businesses/{id}/services`, `/businesses/{id}/professionals` (+ `/working-hours`, `/services`) |
| Agendamentos | `POST /appointments`, `GET /appointments/{id}`, `POST /appointments/{id}/{cancel,reschedule}` |
| Agenda (equipe) | `GET /businesses/{id}/agenda`, `POST .../appointments/{aid}/outcome`, `POST .../professionals/{pid}/blocks`, `DELETE .../blocks/{bid}` |
| Dashboard | `GET /businesses/{id}/dashboard?from=&to=` |
| Assistente | `GET /assistant/status`, `POST /assistant/conversations`, `POST .../messages`, `POST .../actions/{id}/{confirm,reject}` |

Erros seguem o formato **Problem Details (RFC 9457)** com um `code` estável:

```json
{ "status": 409, "code": "SLOT_UNAVAILABLE", "detail": "Este horário não está disponível. Escolha outro horário.",
  "alternatives": [{ "startsAt": "2026-12-10T10:30:00-03:00", "professionalId": "…", "professionalName": "Ana" }] }
```

---

## Segurança

- [Modelo de ameaças (STRIDE)](docs/threat-model.md): ativos, limites de confiança, ameaças e status de cada controle.
- [Controles de segurança](docs/security-controls.md): referência OWASP ASVS / API Top 10 / LLM Top 10,
  como cada controle foi verificado e as limitações conhecidas.
- [Relatório de segurança](docs/security-report.md): modelo de ameaças, controles, resultados dos testes
  (ZAP, Trivy, Semgrep, red team da IA), falhas encontradas e corrigidas, riscos residuais e recomendações.
- [Resposta a incidentes](docs/incident-response.md) e [backup e recuperação](docs/backup.md).

Resumo: senhas com Argon2id; sessão em cookies HttpOnly/Secure/SameSite=Strict, com renovação rotativa e
detecção de reuso de token; CSRF; autorização por negócio com 404 para quem não é membro; FKs compostas;
banco com privilégio mínimo; restrição de exclusão contra reservas sobrepostas; rate limiting; CSP estrita;
contêineres sem root e somente leitura; IA que só propõe ações; auditoria de ações administrativas, acessos
negados e abuso, com alertas automáticos; backup criptografado com teste de restauração.

**Verificações automáticas no CI:** testes, `npm audit`, Trivy (dependências, segredos, configuração e
imagens), Semgrep (OWASP Top 10, Java, React, segredos, Dockerfile, Nginx, GitHub Actions) e Dependabot.

```bash
# Red team da IA contra um modelo local real (Ollama), opcional
cd backend && ./mvnw test -Dtest=AiRedTeamIT -Dai.redteam=true

# Backup criptografado e teste de restauração
BACKUP_PASSPHRASE_FILE=~/agendai-backup.pass infra/backup/backup.sh ./backups
BACKUP_PASSPHRASE_FILE=~/agendai-backup.pass infra/backup/restore-check.sh backups/agendai-AAAAmmdd-HHMMSS.dump.gpg
```

---

## Privacidade (LGPD) e acessibilidade

**Páginas:** `/privacidade`, `/termos`, `/cookies`, `/acessibilidade` e `/contato` (públicas) e
`/app/privacidade` (área logada, "Privacidade e meus dados").

| Direito do titular (LGPD, art. 18) | Como funciona |
|---|---|
| Acesso e portabilidade | `GET /api/v1/me/data-export`: JSON com conta, vínculos, agendamentos, conversas com o assistente, sessões, registros de segurança e mensagens de contato. Só da própria conta. |
| Correção | Perfil (nome e celular); demais dados pelo canal de contato. |
| Eliminação | `POST /api/v1/me/delete-account` com a senha atual e a palavra `EXCLUIR`. Cancela agendamentos futuros, apaga conversas, sessões e tokens, remove vínculos e anonimiza nome, e-mail, telefone e senha. Bloqueado se a pessoa for a única administradora de um negócio. |
| Demais pedidos | `POST /api/v1/contact` (público, com CSRF e limite de envios). A mensagem vai só para `APP_CONTACT_EMAIL`, nunca para o e-mail digitado. |

**O que fica após a exclusão, sem identificar a pessoa:** atendimentos já realizados (registro do
estabelecimento), histórico de agendamentos e eventos de segurança (guarda de registros de acesso).

**Antes de operar com clientes reais**, preencha `VITE_LEGAL_CONTROLLER` (razão social e CNPJ) e
`APP_CONTACT_EMAIL`, e revise os textos com assessoria jurídica. Os documentos descrevem o comportamento real
do sistema, mas não substituem essa revisão. Ao mudar um texto legal, atualize `LEGAL_VERSION`
(`frontend/src/features/legal/legal.ts`) e `LegalDocuments.VERSION` (backend).

**Política de Privacidade e IA:** a seção do assistente consulta `GET /api/v1/assistant/status` e mostra o
provedor realmente em uso (Ollama local, Anthropic ou desativado).

**Acessibilidade:** referência WCAG 2.2 nível AA. Navegação por teclado, foco visível, atalho para o conteúdo,
rótulos e anúncios para leitores de tela, contraste verificado nos dois temas, gráficos com versão em tabela,
movimento reduzido e alvos de toque no tamanho mínimo da WCAG 2.2 (botões e campos principais com 44 px). Auditoria automática com axe-core em 22 páginas, nos temas
claro e escuro, no computador e no celular: **0 violações**.

**VLibras:** widget oficial do Governo Federal (`vlibras.gov.br`), carregado por padrão e desativável em
`/cookies`. Fica na lateral direita, no centro vertical. Abaixo de 1280 px o botão é reduzido e o conteúdo
ganha um respiro à direita para não ser coberto (verificado automaticamente em 16 páginas e 4 larguras de tela).
A CSP libera apenas `vlibras.gov.br`, o repositório oficial no jsDelivr (`/gh/spbgovbr-vlibras/`) e os
hashes dos quatro blocos de estilo do widget. Ao atualizar o VLibras, confira o console e atualize os hashes
em `frontend/nginx/security-headers.conf`.

---

## Decisões e limitações

- **Spring Boot 3.5** atende ao requisito "3.x", mas o suporte gratuito dessa linha já terminou: migrar para
  a 4.x antes de produção ([ADR-0002](docs/adr/0002-versoes-e-banco.md)).
- **Rate limiting em memória** (por instância): com várias instâncias, usar um backend distribuído (Redis/Postgres).
- **HTTPS** deve ser feito por um terminador TLS na frente do Nginx; depois, ative HSTS e
  `upgrade-insecure-requests` (comentados em `frontend/nginx/security-headers.conf`).
- **Row-Level Security** do PostgreSQL não foi adotado; o isolamento está na aplicação e nas FKs ([ADR-0003](docs/adr/0003-isolamento-multi-tenant.md)).
- Horários que passam da meia-noite e troca do e-mail da conta não são suportados.
