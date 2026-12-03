# Modelo de ameaças — AgendAI

> Metodologia: **STRIDE** por limite de confiança. Documento vivo: atualizado ao fim de cada etapa.
> Última revisão: Etapa 3 (negócios, membros, profissionais e serviços).

## 1. Ativos

| Ativo | Sensibilidade | Onde vive |
|---|---|---|
| Credenciais (hash de senha) | Crítica | `users.password_hash` (Argon2id/BCrypt — Etapa 2) |
| Tokens de sessão / refresh / reset | Crítica | Cookies HttpOnly; no banco apenas SHA-256 |
| Dados pessoais (nome, e-mail, telefone) | Alta (LGPD) | `users` |
| Agendamentos e histórico | Alta | `appointments`, `appointment_history` |
| Dados de cada negócio (isolamento) | Alta | todas as tabelas com `business_id` |
| Preços e faturamento | Média/Alta | `services`, snapshot em `appointments` |
| Chave da API de IA | Crítica | variável de ambiente do backend, nunca no frontend |
| Histórico de conversas | Alta | `conversation_messages` |
| Segredos (`.env`) | Crítica | fora do Git (`.gitignore`) |

## 2. Limites de confiança e pontos de entrada

```
[Navegador] ──(1) HTTPS──▶ [Nginx] ──(2)──▶ [Spring Boot] ──(3) JDBC──▶ [PostgreSQL]
                                                 │
                                                 ├──(4) HTTPS──▶ [API do LLM]
                                                 └──(5) SMTP ──▶ [Servidor de e-mail]
```

1. **Navegador → API**: tudo que chega é não confiável (corpo, headers, IDs, cookies).
2. **Nginx → backend**: rede interna; headers `X-Forwarded-*` só são aceitos do proxy.
3. **Backend → banco**: usuário `agendai_app` com DML apenas; DDL só via `agendai_migrator` (Flyway).
4. **Backend → LLM**: as respostas do modelo são **não confiáveis** (podem conter instruções injetadas).
5. **Backend → e-mail**: links de reset usam `APP_PUBLIC_URL` fixo (nunca o header `Host`).

## 3. Atacantes considerados

- **Anônimo na internet**: enumeração de contas, brute force, abuso de endpoints públicos, DoS.
- **Cliente autenticado mal-intencionado**: IDOR/BOLA em agendamentos, manipulação de preço/duração, reservas em massa, prompt injection no assistente.
- **Membro de um negócio** (profissional/admin): acesso a dados de outro negócio, escalada para admin.
- **Conteúdo malicioso cadastrado** (descrição de serviço com instruções para a IA, XSS armazenado).
- **Ameaça interna / vazamento de backup**: leitura direta do banco.

## 4. Ameaças STRIDE e controles

Status: ✅ implementado e testado · 🟡 parcial · ⏳ planejado (etapa)

| # | Categoria | Ameaça | Controle | Status |
|---|---|---|---|---|
| S1 | Spoofing | Credential stuffing / brute force / password spraying | Rate limit por IP **e** por e-mail (Bucket4j), bloqueio progressivo 1/5/15 min, mensagens genéricas | ✅ testado (`RateLimitIT`, `AuthFlowIT.lockout`) |
| S2 | Spoofing | Roubo de sessão via XSS | Tokens só em cookies HttpOnly/Secure/SameSite=Strict, nunca no corpo da resposta; header `Authorization` ignorado | ✅ testado (CSP do frontend: E5/E7) |
| S3 | Spoofing | Reuso de refresh token roubado | Rotação a cada uso; reuso revoga a família inteira; vida absoluta de 30 dias | ✅ testado |
| S4 | Spoofing | Token de reset adivinhável/reutilizável | 256 bits aleatórios, SHA-256 no banco, uso único, 30 min, pedido novo invalida o anterior, token no fragmento `#` da URL | ✅ testado |
| T1 | Tampering | Cliente altera preço/duração | DTO sem esses campos; snapshot no servidor; `CHECK` de coerência início/fim/duração | 🟡 ✅ banco (`ck_appt_ends`), E4 aplicação |
| T2 | Tampering | Reserva sobreposta por concorrência | `EXCLUDE USING gist` + lock por profissional + idempotência | 🟡 ✅ banco (testado), E4 aplicação |
| T3 | Tampering | Vincular recurso de outro negócio | FKs compostas `(id, business_id)` | ✅ testado |
| T4 | Tampering | Mass assignment | DTOs por operação; `fail-on-unknown-properties` | ✅ testado (cadastro e perfil) |
| R1 | Repudiation | Negar cancelamento/alteração | `appointment_history` append-only (REVOKE + trigger) | ✅ testado |
| R2 | Repudiation | Ataques de autenticação sem rastro | `security_events` em transação própria (sobrevive a rollback), append-only, sem segredos | ✅ |
| I1 | Info disclosure | IDOR/BOLA (negócios, serviços, profissionais) | `BusinessAccess` + `findByIdAndBusinessId`; não membro → 404 idêntico a inexistente | ✅ testado (`TenantIsolationIT`); agendamentos: E4 |
| I2 | Info disclosure | Enumeração de contas (login/cadastro/reset) | Respostas idênticas; Argon2 executado em todos os caminhos; e-mails enviados de forma assíncrona após o commit | ✅ testado (corpo idêntico) |
| I3 | Info disclosure | Stack trace / SQL na resposta | `ProblemDetail` genérico; `include-stacktrace: never` | ✅ |
| I4 | Info disclosure | Actuator expondo env/config | Apenas `health` exposto, sem detalhes | ✅ testado |
| I5 | Info disclosure | Vazamento de dados entre conversas da IA | Conversa vinculada a `(user_id, business_id)` | 🟡 schema; E6 |
| D1 | DoS | Abuso de `/availability` e da IA | Rate limit, janela máxima de datas, orçamento de tokens (`ai_usage`) | ⏳ E4/E6 |
| D2 | DoS | Consultas lentas travando conexões | `statement_timeout`, `lock_timeout`, `idle_in_transaction_session_timeout` no papel do app | ✅ |
| D3 | DoS | Corpos de requisição gigantes | Limites de tamanho (Tomcat/Nginx), multipart desabilitado | 🟡 |
| E1 | Elevation | Cliente/profissional executa ação de admin (BFLA) | Deny-by-default + papel **por negócio**; profissional só altera o próprio perfil/agenda | ✅ testado (`TenantIsolationIT`) |
| E5 | Elevation | Convite usado por outra pessoa / rebaixamento de admin | Convite só aceito pela conta com o e-mail convidado; uso único; 7 dias; revogável; convite nunca rebaixa ADMIN | ✅ testado (`InvitationIT`) |
| E6 | Elevation | Negócio sem administrador (remoção concorrente) | Lock do negócio (`FOR UPDATE`) + regra do último admin | ✅ |
| I6 | Info disclosure | Enumeração de contas via convite de membros | Convite em vez de "adicionar usuário": resposta idêntica para qualquer e-mail | ✅ testado |
| I7 | Info disclosure | Vitrine pública expondo dados internos | DTOs públicos próprios: só negócios/serviços/profissionais ativos, sem ids de usuário ou e-mails | ✅ testado |
| T6 | Tampering | Curingas LIKE na busca pública | Escape de `%`, `_` e `\`; consultas parametrizadas | ✅ testado |
| D4 | DoS | Abuso da vitrine pública e de cadastros | Rate limit por IP, página máx. 50, limites de negócios/serviços/profissionais/convites | ✅ |
| S5 | Spoofing | JWT forjado (alg none, chave errada, iss/aud trocados, expirado, sessão inexistente) | HS256 fixo, validação de iss/aud/exp/sid, sessão revalidada no banco a cada requisição | ✅ testado (`JwtValidationIT`) |
| S6 | Spoofing | Acesso após logout/troca de senha | Access token vinculado à sessão (`sid`); revogação tem efeito imediato | ✅ testado |
| T5 | Tampering | CSRF | Double-submit cookie (`XSRF-TOKEN` + `X-XSRF-TOKEN`) + SameSite=Strict | ✅ testado |
| E4 | Elevation | Recuperação de senha alterar identidade/permissões | Reset só altera o hash da senha; e-mail e papéis não são tocados | ✅ |
| E2 | Elevation | App comprometida executa DDL/DROP | Papel do app sem DDL e sem superusuário | ✅ testado |
| E3 | Elevation | CORS amplo permite site malicioso | Allowlist explícita; `*` proibido na inicialização | ✅ testado |
| L1 | LLM01 | Prompt injection (usuário ou dado cadastrado) | System prompt fixo; dados delimitados; ferramentas validadas no backend | ⏳ E6 |
| L2 | LLM06 | IA executa ação sem consentimento | `ai_pending_actions` + confirmação do usuário pela UI, vinculada ao hash do payload | 🟡 schema; E6 |
| L3 | LLM09 | IA inventa horários/preços | UI exibe dados estruturados das ferramentas, não o texto do modelo | ⏳ E6 |

## 5. Limitações conhecidas

- Conflito **bloqueio × agendamento** não é coberto pela restrição de exclusão (tabelas distintas); será tratado por lock na linha do profissional na Etapa 4.
- Horários que atravessam a meia-noite não são suportados (`closes_at > opens_at`).
- Em desenvolvimento a porta do Postgres é publicada apenas em `127.0.0.1`; em produção não deve ser publicada.
- Spring Boot 3.5 é a última linha 3.x; o suporte OSS gratuito dela já terminou. Ver ADR-0002.
- Rate limiting em memória (por instância). Com múltiplas instâncias, usar Bucket4j com backend distribuído.
- Duas renovações simultâneas com o MESMO refresh token (ex.: duas abas) são tratadas como reuso e encerram a sessão; o frontend (E5) serializa as renovações.
- O caminho "e-mail inexistente" da recuperação de senha não grava no banco, uma diferença de poucos milissegundos; o envio do e-mail (parte lenta) é assíncrono em ambos os casos.
- Lista de senhas comuns é curta (referência); recomendável integrar a verificação k-anonymity do Have I Been Pwned.
- Troca de e-mail da conta não está disponível (exigiria verificação do novo endereço); planejada como evolução.
- Row-Level Security não adotado nesta fase; isolamento por política na aplicação + FKs compostas no banco. Ver ADR-0003.
- `PUT` de negócio, profissional e serviço tem semântica de substituição completa: campos omitidos são limpos (o frontend sempre envia o objeto inteiro).
