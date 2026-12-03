# Resposta a incidentes de segurança

Procedimento para investigar, conter e recuperar incidentes no AgendAI, e para aprender com eles. Vale para
suspeitas (alertas automáticos, relatos de usuários) e para incidentes confirmados.

## 1. Papéis

| Papel | Responsabilidade |
|---|---|
| Responsável pelo incidente | Coordena, decide a contenção e registra a linha do tempo |
| Técnico de plantão | Investiga logs e banco, aplica correções |
| Encarregado de dados (LGPD) | Avalia risco aos titulares e conduz as comunicações à ANPD e aos afetados |

Em equipes pequenas, uma pessoa pode acumular papéis, mas cada decisão deve ficar registrada.

## 2. Detecção

Fontes de sinal:

- **Alertas automáticos** (`SecurityAlertJob`, a cada minuto, sobre os últimos 10 minutos). Cada alerta gera
  evento `SECURITY_ALERT`, log `WARN` com o marcador `SECURITY_ALERT` e e-mail para `APP_SECURITY_ALERT_EMAIL`.

  | Regra | Gatilho | Indica |
  |---|---|---|
  | `BRUTE_FORCE_IP` | 20 ou mais falhas de login do mesmo IP | Força bruta ou credential stuffing |
  | `PASSWORD_SPRAYING` | 5 ou mais contas diferentes com falha a partir do mesmo IP | Password spraying |
  | `TOKEN_REUSE` | Refresh token reapresentado depois de trocado | Roubo de sessão |
  | `AUTHZ_PROBING` | 10 ou mais acessos negados para o mesmo usuário | Sondagem de ids (BOLA/IDOR) |
  | `RATE_LIMIT_ABUSE` | Limites excedidos repetidamente pelo mesmo IP | Automação abusiva, negação de serviço |
  | `MASS_LOCKOUT` | 5 ou mais contas bloqueadas em 10 minutos | Ataque distribuído contra contas |

- **Trilha de auditoria** (`security_events`): logins, sessões, senha, exclusão de conta, exportação de dados,
  ações administrativas (serviços e preços, equipe, convites, permissões, horários, bloqueios), acessos
  negados e limites excedidos.
- **Histórico de agendamentos** (`appointment_history`, somente inserção): quem criou, cancelou, remarcou.
- **Relatos** pelo canal de contato (assuntos Suporte e Privacidade).

## 3. Classificação

| Severidade | Exemplos | Tempo de reação |
|---|---|---|
| Crítica | Vazamento de dados pessoais, acesso entre negócios, segredo exposto, execução de código | Imediato |
| Alta | Sessão roubada, conta comprometida, alteração indevida de preços ou permissões | Até 4 horas |
| Média | Força bruta sem sucesso, abuso de limites, sondagem bloqueada | Até 1 dia útil |
| Baixa | Varreduras automáticas, falsos positivos | Revisão semanal |

## 4. Investigação

Consultas úteis (somente leitura; rode com um usuário de leitura ou pelo superusuário em ambiente controlado):

```sql
-- Linha do tempo de um IP ou usuário nas últimas 24 horas
SELECT created_at, event_type, user_id, host(ip_address) AS ip, details
  FROM agendai.security_events
 WHERE created_at > now() - interval '24 hours'
   AND (host(ip_address) = '203.0.113.10' OR user_id = '00000000-0000-0000-0000-000000000000')
 ORDER BY created_at;

-- Ações administrativas de um negócio (preços, equipe, permissões)
SELECT created_at, event_type, user_id, details
  FROM agendai.security_events
 WHERE details ->> 'businessId' = '00000000-0000-0000-0000-000000000000'
 ORDER BY created_at DESC LIMIT 200;

-- Alterações de um agendamento
SELECT created_at, action, from_status, to_status, actor_user_id, actor_source, details
  FROM agendai.appointment_history WHERE appointment_id = '00000000-0000-0000-0000-000000000000'
 ORDER BY created_at;
```

Logs da aplicação: `docker compose logs backend` (em produção, JSON no formato ECS, procurar `SECURITY_ALERT`
e `security-audit`). Preserve as evidências antes de mudar qualquer coisa: exporte as linhas relevantes e
copie os logs com data e hora.

## 5. Contenção

| Situação | Ação |
|---|---|
| Conta comprometida | Pedir ao titular para trocar a senha (encerra as outras sessões). Se ele não tiver acesso: `UPDATE agendai.users SET status = 'DISABLED' WHERE id = ...` (a sessão deixa de valer na próxima requisição) e revogar as sessões: `UPDATE agendai.refresh_tokens SET revoked_at = now() WHERE user_id = ... AND revoked_at IS NULL` |
| IP abusivo | Bloquear no Nginx (`deny 203.0.113.10;` no `location /api/`) ou no firewall e recarregar o Nginx |
| Segredo exposto (`JWT_SECRET`) | Gerar novo segredo, atualizar o `.env` e reiniciar o backend. Todos os tokens de acesso deixam de valer; as pessoas entram de novo |
| Senha do banco exposta | `ALTER ROLE agendai_app PASSWORD '...'` com uma senha nova, atualizar o `.env` e reiniciar o backend |
| Chave da IA exposta | Revogar a chave no console do provedor, criar outra e reiniciar o backend |
| Abuso da IA ou do custo | `AI_PROVIDER` sem chave (o assistente fica indisponível sem afetar o resto) ou reduzir `AI_MONTHLY_TOKEN_BUDGET_PER_BUSINESS` |
| Falha explorável no código | Tirar a funcionalidade do ar (feature desativada ou rota bloqueada no Nginx) até a correção |

## 6. Erradicação e recuperação

1. Corrigir a causa (código, configuração ou dependência) com teste de regressão que reproduza o ataque.
2. Rodar a suíte completa, o Trivy e o Semgrep antes de publicar.
3. Se dados foram alterados indevidamente, restaurar a partir do histórico (`appointment_history`,
   `security_events.details` com antes e depois de preços) ou do backup (veja [backup.md](backup.md)),
   sempre primeiro em banco temporário com `infra/backup/restore-check.sh`.
4. Monitorar os alertas com atenção redobrada por 72 horas.

## 7. Comunicação (LGPD, art. 48)

Se o incidente puder causar risco ou dano relevante aos titulares (dados pessoais expostos, alterados ou
perdidos), o encarregado deve comunicar a ANPD e os titulares afetados em prazo razoável, conforme a
regulamentação vigente da ANPD. A comunicação deve conter:

- descrição dos dados afetados e dos titulares envolvidos;
- medidas técnicas e de segurança usadas para proteger os dados;
- riscos relacionados ao incidente;
- medidas adotadas para reverter ou reduzir os efeitos;
- motivos de eventual demora na comunicação.

Comunicar também os estabelecimentos afetados, que são controladores dos dados dos próprios clientes.

## 8. Análise posterior

Em até 5 dias úteis depois do encerramento, registrar:

- linha do tempo (detecção, contenção, correção, comunicação);
- causa raiz e por que os controles existentes não impediram ou não detectaram antes;
- ações corretivas com responsável e prazo (novos testes, novas regras de alerta, mudanças de processo);
- atualização do [modelo de ameaças](threat-model.md) e do [relatório de segurança](security-report.md).
