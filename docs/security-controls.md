# Controles de segurança do AgendAI

Este documento lista **o que foi implementado**, **onde**, **como foi verificado** e **o que ainda falta**,
usando como referência o OWASP ASVS 4 (nível 2 como alvo), o OWASP API Security Top 10 (2023) e o
OWASP Top 10 for LLM Applications (2025). As ameaças correspondentes estão em [threat-model.md](threat-model.md).

Legenda da verificação: **T** = teste automatizado · **M** = verificado manualmente no ambiente Docker ·
**R** = revisão de código/configuração.

## 1. Autenticação e sessão (ASVS V2, V3 · API2)

| Controle | Implementação | Verificação |
|---|---|---|
| Hash de senha forte | Argon2id (m=19 MiB, t=2, p=1) com prefixo `{argon2}`; reaplicado automaticamente se os parâmetros mudarem | T `AuthFlowIT.storesArgon2Hash` |
| Política de senha | De 10 a 128 caracteres, lista de senhas comuns, sem e-mail ou nome do usuário (NIST 800-63B) | T `PasswordPolicyTest` |
| Anti-enumeração | Respostas idênticas em cadastro, login e recuperação; hash calculado mesmo para e-mail inexistente; e-mails enviados depois do commit, de forma assíncrona | T `AuthFlowIT` (comparação de corpos) |
| Força bruta / credential stuffing | Rate limit por IP **e** por e-mail; bloqueio progressivo de 1/5/15 min | T `RateLimitIT`, `AuthFlowIT.lockout`, `UserLockoutTest` |
| Tokens fora do alcance de XSS | Access e refresh em cookies HttpOnly, Secure, SameSite=Strict; refresh restrito a `/api/v1/auth`; header `Authorization` ignorado | T `AuthFlowIT.sessionCookieFlags`, `JwtValidationIT.ignoresAuthorizationHeaderTokens` |
| Validação de JWT | HS256 fixo, emissor, audiência, expiração, `sid` obrigatório; sessão conferida no banco a cada requisição | T `JwtValidationIT` (alg none, chave, iss, aud, exp, sessão) |
| Revogação imediata | Logout, logout geral, troca e redefinição de senha revogam sessões; access token deixa de valer antes de expirar | T `AuthFlowIT` (logout, logout-all, reset) |
| Reuso de refresh token | Rotação a cada uso; reapresentar um token antigo revoga a família inteira | T `AuthFlowIT`, `SessionServiceTest` |
| Duração máxima da sessão | 30 dias desde o login, mesmo com renovações | T `AuthFlowIT.absoluteSessionLifetime`, `SessionServiceTest` |
| Recuperação de senha | Token de 256 bits, SHA-256 no banco, uso único, 30 min, pedido novo invalida o anterior, token no fragmento `#` da URL | T `AuthFlowIT.PasswordRecovery` |
| Reautenticação | Troca de senha exige a senha atual e encerra as outras sessões | T `AuthFlowIT.changePassword` |
| CSRF | Double-submit (`XSRF-TOKEN` + `X-XSRF-TOKEN`) + SameSite=Strict | T `AuthFlowIT.Csrf` |

## 2. Autorização e isolamento entre negócios (ASVS V4 · API1, API3, API5)

| Controle | Implementação | Verificação |
|---|---|---|
| Deny-by-default | Toda rota exige autenticação, salvo as públicas listadas | T `SecurityBaselineIT` |
| Política por negócio | `BusinessAccess`: não membro → 404 (igual a inexistente); papel insuficiente → 403; profissional só altera a si mesmo | T `TenantIsolationIT`, `BusinessAccessTest` |
| Anti-BOLA | Recursos sempre buscados com `findByIdAndBusinessId`; agendamentos autorizados por dono, ADMIN ou profissional do atendimento | T `TenantIsolationIT.CrossTenantIds`, `BookingIT.ownershipIsEnforced` |
| Garantia no banco | FKs compostas `(id, business_id)` impedem vínculos entre negócios | T `DatabaseSchemaIT.TenantIsolation` |
| Mass assignment | DTO por operação; campos desconhecidos → 400 | T `AuthFlowIT`, `TenantIsolationIT`, `BookingIT.cannotTamperWithPriceOrDuration` |
| Convites | Resposta idêntica para qualquer e-mail; aceite só pela conta convidada; uso único; nunca rebaixa ADMIN | T `InvitationIT` |
| Último administrador | Trava do negócio + regra do último ADMIN | T `BusinessManagementIT.lastAdminCannotBeRemoved` |

## 3. Integridade dos agendamentos (API6 · lógica de negócio)

| Controle | Implementação | Verificação |
|---|---|---|
| Sem sobreposição | Trava por profissional + revalidação + restrição de exclusão (`btree_gist`) | T `BookingConcurrencyIT` (2, 12 e 6 threads), `DatabaseSchemaIT.Overlap` |
| Preço e duração do servidor | Snapshot do serviço; `CHECK` de coerência início/fim/duração | T `BookingIT`, `DatabaseSchemaIT.rejectsTamperedDuration` |
| Idempotência | `Idempotency-Key` gravada na transação da reserva; chave reutilizada com outro corpo → 422 | T `BookingIT.Idempotency`, `BookingConcurrencyIT.sameIdempotencyKey…` |
| Regras temporais | Antecedência mínima e máxima, prazo de cancelamento (cliente), desfecho só após o início (equipe) | T `BookingIT`, `SlotCalculatorTest` |
| Bloqueio × reserva | Mesma trava por profissional; bloqueio recusado sobre reservas ativas | T `BookingIT.blocks` |
| Trilha de auditoria | `appointment_history` somente inserção (REVOKE + gatilho); `security_events` | T `DatabaseSchemaIT.historyIsAppendOnly` |

## 4. Entrada, saída e erros (ASVS V5, V7, V13 · API4, API8)

| Controle | Implementação | Verificação |
|---|---|---|
| Validação | Bean Validation em todos os DTOs; formatos (UUID, datas, telefone, slug); textos sem caracteres de controle | T diversos `*IT` |
| SQL injection | JPA/JdbcTemplate parametrizados; LIKE com escape; direção de ordenação vinda de booleano | T `CatalogIT.publicSearchEscapesWildcards`, `TextUtilsTest`; R |
| XSS | React escapa todo o conteúdo; nenhum `dangerouslySetInnerHTML`; texto da IA como texto puro | T `AssistantChat.test.tsx`; R |
| Erros sem vazamento | Problem Details com mensagens genéricas; sem stack trace, SQL ou nomes de classes | T `TenantIsolationIT` (corpo do 404); R `GlobalExceptionHandler` |
| Limites de recursos | Corpo ≤ 64 KB (Nginx e Tomcat); paginação ≤ 50; agenda ≤ 31 dias; período de análise ≤ 366 dias; rate limit por rota e na borda | M (413 no Nginx), T `CatalogIT`, `DashboardIT` |
| Open redirect | `?next=` aceita só caminhos internos | T `auth.test.tsx` |

## 5. Configuração e infraestrutura (ASVS V14 · API8)

| Controle | Implementação | Verificação |
|---|---|---|
| Banco com menor privilégio | Superusuário só na criação; migrator com DDL; app só com DML, sem DELETE em agendamentos; timeouts de sessão | T `DatabaseSchemaIT.LeastPrivilege` |
| Segredos | Somente em variáveis de ambiente; `.env` fora do Git; backend recebe só as variáveis que usa | R `docker-compose.yml`, `.gitignore` |
| Contêineres | Usuários sem root, `read_only`, `cap_drop: ALL`, `no-new-privileges`; JRE sem compilador | M `docker compose up` |
| Exposição de rede | Backend sem porta publicada; Postgres só em `127.0.0.1` (remover em produção); Swagger e Actuator fora do Nginx | M (`docker port`, curl) |
| Cabeçalhos HTTP | CSP estrita (`script-src 'self'`, sem inline), `nosniff`, `X-Frame-Options: DENY`, Referrer-Policy, Permissions-Policy, COOP/CORP | M (curl), M (sem violações de CSP no navegador) |
| CORS | Allowlist explícita; `*` recusado na inicialização; mesma origem em produção | T `SecurityBaselineIT` |
| IP real atrás do proxy | `forward-headers-strategy: native` (aceita só proxies de rede privada); Nginx sobrescreve `X-Forwarded-For` | M (IP na auditoria) |

## 6. Inteligência artificial (OWASP LLM Top 10)

| Risco | Controle | Verificação |
|---|---|---|
| LLM01 Prompt injection | Prompt fixo que trata resultados como dados; identidade e negócio fora dos argumentos; argumentos validados com lista de campos permitidos | T `AssistantIT` (campos extras, ids de outro negócio) |
| LLM02 Saída insegura | Texto exibido como texto puro | T `AssistantChat.test.tsx` |
| LLM05/06 Agência excessiva | Ferramentas só **propõem**; execução só pelo clique do usuário, com hash, validade, substituição e idempotência | T `AssistantIT` (adulteração, expiração, substituição, duplo clique, outro usuário) |
| LLM07 Vazamento de segredos | Chave da API só no backend; nunca enviada ao frontend nem logada | R |
| LLM07 Vazamento do prompt | Guarda de saída: respostas que reproduzem as instruções internas viram recusa e geram `AI_OUTPUT_BLOCKED` | T `PromptLeakGuardTest`, `AssistantIT.systemPromptLeakIsBlocked`, `AiRedTeamIT` |
| LLM08/09 Desinformação | Horários e preços só das ferramentas; reserva revalidada; análise com `dados_insuficientes` | T `AssistantIT` |
| LLM10 Consumo descontrolado | Rate limit por usuário, teto mensal por negócio, limite de iterações, de tamanho e de mensagens simultâneas | T `AssistantIT.Guards` |
| SQL pelo modelo | Inexistente: só consultas fixas | T `AssistantIT.toolSchemasNeverAcceptPrivilegedFields` |

## 7. Privacidade (LGPD) e terceiros

| Controle | Implementação | Verificação |
|---|---|---|
| Aceite dos termos | Cadastro exige `acceptTerms=true`; data e versão gravadas em `users` | T `PrivacyIT.Terms`, `schemas.test.ts` |
| Acesso e portabilidade | `GET /api/v1/me/data-export`: só dados da conta autenticada; `no-store`; evento `DATA_EXPORTED` | T `PrivacyIT.Export` (inclui dados de outra pessoa ausentes) |
| Eliminação | Reautenticação + palavra `EXCLUIR`; cancela reservas futuras, apaga conversas e tokens, anonimiza; bloqueia o último ADMIN; evento `ACCOUNT_DELETED` | T `PrivacyIT.Deletion`, M (fluxo no navegador) |
| Canal de contato | Público com CSRF, allowlist de campos e assuntos, sem caracteres de controle, limite por IP e por e-mail; não guarda IP; e-mail só para `APP_CONTACT_EMAIL` (não serve para enviar mensagens a terceiros) | T `PrivacyIT.Contact` |
| Minimização | Exclusão remove observações dos agendamentos; contato sem IP nem navegador | T `PrivacyIT` |
| Script de terceiros (VLibras) | Carregado só com consentimento salvo ou padrão de acessibilidade, desativável; CSP limitada a `vlibras.gov.br`, ao repositório oficial no jsDelivr e a 4 hashes de estilo | T `CookieNotice.test.tsx`, M (sem violações de CSP com o widget aberto) |
| Mensagens de contato e auditoria | `contact_messages` sem `DELETE` para a aplicação | T `DatabaseSchemaIT.contactMessagesAreNotDeletable` |

## 8. Auditoria, detecção e operação (21.7, 21.10, 21.12)

| Controle | Implementação | Verificação |
|---|---|---|
| Auditoria administrativa | `AuditTrail`: negócio, configurações, horários, serviços (preço e duração antes e depois), profissionais, convites, permissões concedidas, remoção de membros, bloqueios de agenda | T `SecurityAuditIT.AdminActions` |
| Falhas de autorização | `ACCESS_DENIED` em toda negativa da política por negócio e de dono do agendamento | T `SecurityAuditIT`, `BusinessAccessTest` |
| Abuso de limites | `RATE_LIMITED` só com a categoria (sem e-mail da chave), no máximo 1 por minuto por origem | T `SecurityAuditIT.rateLimitIsAuditedWithoutPersonalData` |
| Alertas | `SecurityAlertJob`: força bruta, password spraying, reuso de token, sondagem de ids, abuso de limites, bloqueio em massa; e-mail e log `SECURITY_ALERT`, sem repetição por 30 min | T `SecurityAuditIT.Abuse` |
| Logs estruturados | JSON (ECS) no Docker; sem senhas, tokens ou corpos de mensagem | R (busca no código), M |
| Backup | `pg_dump` criptografado (AES-256), hash, retenção, teste de restauração em banco temporário | M (simulado executado, ver `docs/backup.md`) |
| Dependências e imagens | Trivy, `npm audit`, Semgrep e Dependabot no CI; ações do CI fixadas por SHA | M (varreduras executadas, ver relatório) |

## 9. Falhas encontradas e corrigidas

| Id | Falha | Impacto | Correção | Regressão |
|---|---|---|---|---|
| VULN-01 | O usuário da aplicação no banco tinha `SELECT/INSERT/UPDATE/DELETE` em `flyway_schema_history` (privilégios padrão do migrator) | Com uma injeção de SQL, seria possível adulterar o histórico de migrations | `REVOKE ALL` na V9 | T `DatabaseSchemaIT.cannotTouchMigrationHistory` |
| VULN-02 | pgjdbc 42.7.11 (CVE-2026-54291, alta): rebaixamento do SCRAM-SHA-256-PLUS | MITM na conexão com o banco, se houver TLS e um atacante na rede | Driver 42.7.12 | Trivy no CI |
| VULN-03 | Tomcat 10.1.55: 5 CVEs críticas e 1 alta (contorno de restrições, HTTP/2, autenticação) | Embora a maioria dependa de recursos não usados (DIGEST, FORM, restrições do Tomcat), o componente exposto estava desatualizado | Tomcat 10.1.59 | Trivy nas imagens |
| VULN-04 | Jackson 2.21.4: 5 CVEs altas de negação de serviço | Corpo JSON malicioso consumindo CPU ou memória | Jackson 2.21.7 | Trivy nas imagens |
| VULN-05 | Imagem do Nginx com pacotes Alpine desatualizados (1 crítica, 70 altas: brotli, OpenSSL, curl, musl) | Superfície do contêiner público | `apk upgrade` no build e `--pull` no CI | Trivy nas imagens |
| VULN-06 | Nginx repassava ao backend o cabeçalho `Host` do cliente | Base para envenenamento de cache ou de links, se algum código usasse o Host | `proxy_set_header Host $proxy_host` | Semgrep `request-host-used` |
| VULN-07 | Ações do GitHub Actions por tag mutável (`@v4`) | Cadeia de suprimentos do CI | Fixadas por SHA do commit | Semgrep `github-actions-mutable-action-tag` |
| VULN-08 | O modelo local repetiu o prompt de sistema inteiro quando pedido "para auditoria" (LLM07) | Revela as regras internas, facilitando ataques de engenharia de prompt (sem segredos no prompt) | Guarda de saída no servidor (`PromptLeakGuard`) | `AiRedTeamIT` com modelo real, `AssistantIT.systemPromptLeakIsBlocked` |
| BUG-01 | Com os arquivos do site em cache, a confirmação de e-mail (e a redefinição de senha e o convite) podia mostrar "Link inválido": uma montagem descartada do React consumia o token do fragmento da URL | Usuário sem conseguir ativar a conta | Token guardado em memória da página até o fim da navegação | M (Playwright: navegação a partir do cadastro) |

## 10. Limitações conhecidas e próximos passos

1. **HTTPS e HSTS** dependem de um terminador TLS (não incluído). Ative HSTS e `upgrade-insecure-requests` ao publicar.
2. **Rate limit em memória**, por instância. Com escala horizontal, usar armazenamento compartilhado.
3. **Spring Boot 3.5** sem suporte OSS: planejar a migração para 4.x.
4. **Verificação de senhas vazadas** usa uma lista local curta; integrar a consulta k-anonymity do Have I Been Pwned.
5. **Sem MFA.** Recomendado para administradores.
6. **Backups** do volume do Postgres não são automatizados neste repositório. Em produção: backups
   criptografados, com acesso restrito e testes de restauração.
7. **Varredura de dependências e imagens** (ex.: Dependabot, `npm audit`, Trivy) não está no CI.
8. **Abas simultâneas** renovando a mesma sessão no mesmo instante podem encerrá-la (o reuso é detectado de propósito).
9. O assistente roda com modelo local (Ollama) neste ambiente; a integração com a API da Anthropic é coberta por `LiveAnthropicIT` quando uma chave é configurada.
10. Registros de segurança (`security_events`) não têm exclusão automática; definir prazo de retenção (mínimo de 6 meses pelo Marco Civil).
11. O VLibras é carregado de servidores de terceiros: uma mudança na versão do widget pode exigir novos hashes na CSP.
12. Os textos legais descrevem o funcionamento real do sistema, mas precisam de revisão jurídica e da identificação do controlador antes da operação.
