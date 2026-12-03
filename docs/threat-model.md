# Modelo de ameaças do AgendAI

> Metodologia: **STRIDE** por limite de confiança. Documento vivo: atualizado ao fim de cada etapa.
> Última revisão: Etapa 7 (dashboard, Docker e endurecimento). Controles e verificação: [security-controls.md](security-controls.md).

## 1. Ativos

| Ativo | Sensibilidade | Onde vive |
|---|---|---|
| Credenciais (hash de senha) | Crítica | `users.password_hash` (Argon2id, Etapa 2) |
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
6. **Navegador → VLibras (gov.br)**: script de terceiro carregado no próprio site; limitado pela CSP e
   desativável pelo usuário. É o único código de terceiros executado na página.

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
| S2 | Spoofing | Roubo de sessão via XSS | Tokens só em cookies HttpOnly/Secure/SameSite=Strict, nunca no corpo nem no `localStorage`; React escapa todo conteúdo (sem `dangerouslySetInnerHTML`); sem scripts inline e fontes locais (CSP estrita viável) | ✅ testado (CSP no Nginx: E7) |
| S7 | Spoofing | Open redirect após login (`?next=`) | Só caminhos internos (`/…`, recusa `//` e `/\`) | ✅ testado (`auth.test.tsx`) |
| S8 | Spoofing | Renovações paralelas confundidas com roubo de token | Renovação *single-flight* no cliente HTTP | ✅ testado (`client.test.ts`) |
| I8 | Info disclosure | Tokens de e-mail no histórico/Referer | Token lido do fragmento `#` e removido da URL imediatamente | ✅ |
| S3 | Spoofing | Reuso de refresh token roubado | Rotação a cada uso; reuso revoga a família inteira; vida absoluta de 30 dias | ✅ testado |
| S4 | Spoofing | Token de reset adivinhável/reutilizável | 256 bits aleatórios, SHA-256 no banco, uso único, 30 min, pedido novo invalida o anterior, token no fragmento `#` da URL | ✅ testado |
| T1 | Tampering | Cliente altera preço/duração/status | DTO sem esses campos (extras → 400); snapshot do serviço no servidor; `CHECK` de coerência no banco | ✅ testado (`BookingIT`) |
| T2 | Tampering | Reserva sobreposta por concorrência | Trava por profissional + revalidação + `EXCLUDE USING gist` + idempotência | ✅ testado (`BookingConcurrencyIT`) |
| T7 | Tampering | Reenvio/duplicação de reserva | Idempotency-Key obrigatória, gravada na mesma transação; chave reutilizada com outro corpo → 422 | ✅ testado |
| T8 | Tampering | Cancelar/remarcar reserva de terceiros (IDOR) | Autorização por agendamento: cliente dono, ADMIN do negócio ou profissional do atendimento; demais → 404 | ✅ testado |
| T9 | Tampering | Burlar prazo de cancelamento ou alterar desfecho | Prazo aplicado no servidor ao cliente; desfecho só pela equipe e após o início | ✅ testado |
| T10 | Tampering | Bloqueio × agendamento em corrida | Mesma trava por profissional; bloqueio recusado sobre agendamentos ativos; `ex_blocks_overlap` | ✅ testado |
| T3 | Tampering | Vincular recurso de outro negócio | FKs compostas `(id, business_id)` | ✅ testado |
| T4 | Tampering | Mass assignment | DTOs por operação; `fail-on-unknown-properties` | ✅ testado (cadastro e perfil) |
| R1 | Repudiation | Negar cancelamento/alteração | `appointment_history` append-only (REVOKE + trigger) | ✅ testado |
| R2 | Repudiation | Ataques de autenticação sem rastro | `security_events` em transação própria (sobrevive a rollback), append-only, sem segredos | ✅ |
| I1 | Info disclosure | IDOR/BOLA (negócios, serviços, profissionais, agendamentos, agenda) | `BusinessAccess` + `findByIdAndBusinessId`; não autorizado → 404 idêntico a inexistente; profissional vê só a própria agenda | ✅ testado |
| I2 | Info disclosure | Enumeração de contas (login/cadastro/reset) | Respostas idênticas; Argon2 executado em todos os caminhos; e-mails enviados de forma assíncrona após o commit | ✅ testado (corpo idêntico) |
| I3 | Info disclosure | Stack trace / SQL na resposta | `ProblemDetail` genérico; `include-stacktrace: never` | ✅ |
| I4 | Info disclosure | Actuator expondo env/config | Apenas `health` exposto, sem detalhes | ✅ testado |
| I5 | Info disclosure | Vazamento de dados entre conversas/usuários da IA | Conversa vinculada a `(user_id, business_id)`; consultas sempre pelo dono; ação de outra conversa → 404 | ✅ testado (`AssistantIT`) |
| D1 | DoS | Abuso de `/availability`, reservas em massa e da IA | Rate limit por IP/usuário; 1 dia por consulta; busca de próximos horários limitada a 31 dias/10 itens; máx. 5 reservas futuras por cliente e negócio; agenda até 31 dias; orçamento de tokens da IA (E6) | ✅ (IA: E6) |
| D2 | DoS | Consultas lentas travando conexões | `statement_timeout`, `lock_timeout`, `idle_in_transaction_session_timeout` no papel do app | ✅ |
| D3 | DoS | Corpos de requisição gigantes e rajadas | Corpo ≤ 64 KB no Nginx e no Tomcat, multipart desabilitado, `limit_req` na borda | ✅ verificado (413) |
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
| L1 | LLM01 | Prompt injection (usuário ou dado cadastrado) | Prompt fixo que trata resultados como dados; identidade/negócio fora dos argumentos; validação de argumentos e campos permitidos; nada é executado sem o clique do usuário | ✅ testado (argumentos extras, ids de outro negócio) |
| L4 | LLM02 | Saída insegura do modelo (XSS) | Texto do modelo exibido como texto puro (React), sem HTML/Markdown | ✅ testado (`AssistantChat.test.tsx`) |
| L5 | LLM05/08 | Acesso excessivo do modelo a dados | Ferramentas de escopo mínimo; sem SQL; análise só para ADMIN, revalidado a cada mensagem | ✅ testado |
| L6 | LLM10 | Consumo descontrolado (custo/DoS) | Rate limit por usuário, teto mensal de tokens por negócio, limite de iterações, tamanho de mensagem e conversa, uma mensagem por vez | ✅ testado |
| L7 | LLM07 | Vazamento da chave da API | Chave só em variável de ambiente do backend; nunca exposta ao frontend nem logada | ✅ |
| L8 | LLM07 | Modelo revela o prompt de sistema sob pedido do usuário | Guarda de saída compara a resposta com as instruções e troca por recusa; evento `AI_OUTPUT_BLOCKED` | ✅ encontrado pelo red team, corrigido e testado |
| I9 | Info disclosure | Swagger/Actuator/stack expostos em produção | Nginx só repassa `/api/`; backend sem porta publicada; Actuator só `health` | ✅ verificado no Docker |
| E7 | Elevation | Fuga do contêiner / escalada no host | Usuários sem root, `read_only`, `cap_drop: ALL`, `no-new-privileges` | ✅ configurado |
| I10 | Info disclosure | Exportar dados de outra pessoa (LGPD) | Identidade só do token, sem parâmetro de id; resposta `no-store` | ✅ testado |
| E8 | Elevation | Excluir a conta de alguém com sessão roubada ou CSRF | Senha atual + palavra `EXCLUIR` + CSRF; último ADMIN bloqueado | ✅ testado |
| D5 | DoS | Spam no formulário de contato ou uso como envio de e-mails a terceiros | Limite por IP e por e-mail; mensagem vai só para a caixa interna | ✅ testado |
| T11 | Tampering | Script do VLibras comprometido na origem | CSP restrita ao domínio e ao repositório oficiais; hashes de estilo; desativável | ⚠️ risco residual aceito (acessibilidade) |
| E9 | Elevation | App com privilégios no histórico do Flyway (VULN-01) | `REVOKE ALL` na V9 | ✅ corrigido e testado |
| L2 | LLM06 | IA executa ação sem consentimento | Ferramentas só PROPÕEM; execução apenas por `POST …/confirm` do próprio usuário, com hash do payload, validade de 10 min, proposta nova expira a anterior e idempotência | ✅ testado (adulteração, expiração, substituição, duplo clique) |
| L3 | LLM09 | IA inventa horários/preços | Horários só de `consultar_disponibilidade`; reserva revalidada; cartão e atalhos montados com dados do servidor | ✅ testado |

## 5. Limitações conhecidas

- Conflito **bloqueio × agendamento** não é coberto pela restrição de exclusão (tabelas distintas); é tratado pela trava na linha do profissional (testado).
- Horários que atravessam a meia-noite não são suportados (`closes_at > opens_at`).
- Em desenvolvimento a porta do Postgres é publicada apenas em `127.0.0.1`; em produção não deve ser publicada.
- Spring Boot 3.5 é a última linha 3.x; o suporte OSS gratuito dela já terminou. Ver ADR-0002.
- Rate limiting em memória (por instância). Com múltiplas instâncias, usar Bucket4j com backend distribuído.
- Duas renovações simultâneas com o MESMO refresh token em ABAS diferentes ainda podem ser tratadas como reuso (dentro de uma aba o frontend serializa). Mitigação futura: `BroadcastChannel` entre abas ou pequena janela de tolerância no servidor.
- O caminho "e-mail inexistente" da recuperação de senha não grava no banco, uma diferença de poucos milissegundos; o envio do e-mail (parte lenta) é assíncrono em ambos os casos.
- Lista de senhas comuns é curta (referência); recomendável integrar a verificação k-anonymity do Have I Been Pwned.
- Troca de e-mail da conta não está disponível (exigiria verificação do novo endereço); planejada como evolução.
- Row-Level Security não adotado nesta fase; isolamento por política na aplicação + FKs compostas no banco. Ver ADR-0003.
- `PUT` de negócio, profissional e serviço tem semântica de substituição completa: campos omitidos são limpos (o frontend sempre envia o objeto inteiro).
- Em dias de fim do horário de verão (horário local repetido) vale a primeira ocorrência; o Brasil não adota horário de verão atualmente.
- Rate limit e limite de reservas por cliente reduzem, mas não eliminam, reservas abusivas com várias contas; confirmação por SMS ou sinal (depósito) ficam como evolução.
- A trava de conversa (`busy_until`) expira em 3 min: se o processo cair no meio de uma resposta, a conversa fica bloqueada até lá.
- O assistente não foi testado contra a API real neste ambiente (sem chave); `LiveAnthropicIT` cobre isso quando habilitado.
