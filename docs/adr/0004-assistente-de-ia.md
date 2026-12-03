# ADR-0004 — Assistente de IA (agendamento e análise)

**Status:** aceito (Etapa 6)

## Decisões

**Superfície:** Messages API com loop manual de ferramentas, hospedado no próprio backend (não Managed Agents).
O assistente precisa consultar o banco do AgendAI, respeitar a autorização por negócio e passar pelas
mesmas regras de agendamento já testadas. Por isso as ferramentas rodam dentro da aplicação Java, e o
loop é nosso: limite de iterações, persistência e controle de custos ficam sob nosso controle.

**Provedor trocável:** `LlmProvider` é uma porta neutra (`LlmRequest` → `LlmResult`, histórico em
`ChatEntry`). `AnthropicProvider` usa o SDK oficial `com.anthropic:anthropic-java`. Outro provedor é
outra implementação, selecionada por `AI_PROVIDER`. Respostas armazenadas guardam o nome do provedor: ao
trocar, só o texto das respostas antigas é reaproveitado.

**Opção gratuita:** `OllamaProvider` (`AI_PROVIDER=ollama`) usa um modelo local via `POST /api/chat` do
Ollama. Como o Ollama não identifica as chamadas de ferramenta, o provedor gera ids e os guarda no payload
junto com a mensagem original, para ligar cada resultado à sua chamada. Os dados não saem da máquina;
em troca, a qualidade e a velocidade dependem do hardware e de um modelo bem menor.

**Modelo:** padrão `claude-opus-5-5`, configurável (`AI_MODEL`), com `effort` configurável (`AI_EFFORT`,
padrão `medium`). Raciocínio adaptativo (sempre ligado nesse modelo). Com `AI_REFUSAL_FALLBACK=true`, recusas
de classificadores de segurança são roteadas pelo servidor para outro modelo (`fallbacks: "default"`,
beta `server-side-fallback-2026-07-01`).

**Histórico só cresce:** a resposta completa do modelo (incluindo blocos de raciocínio) é guardada e
reenviada intacta. Nada no histórico é editado ou removido: o modelo exige os blocos de volta, e a API
verifica se o histórico foi alterado.

**Cache de prompt:** instruções fixas primeiro (com `cache_control`), contexto variável (data/hora, negócio)
depois, em bloco separado.

## Ferramentas

| Cliente (`CUSTOMER`) | Administrador (`ANALYTICS`) |
|---|---|
| `consultar_servicos` | `resumo_do_periodo` |
| `consultar_disponibilidade` | `servicos_por_procura` |
| `consultar_agendamentos_do_usuario` | `demanda_por_horario` |
| `criar_agendamento` (só propõe) | `taxa_de_ocupacao` |
| `cancelar_agendamento` (só propõe) | |

- Nenhum argumento identifica usuário ou negócio: ambos vêm da sessão e da conversa.
- Os argumentos passam por validação no servidor (tipos, formatos, tamanhos e campos permitidos). Erros
  voltam ao modelo como `tool_result` com `is_error`.
- A análise usa consultas fixas e parametrizadas (`AnalyticsQueries`), sem SQL vindo do modelo, e devolve
  `dados_insuficientes` quando não há dados.

## Confirmação explícita

1. `criar_agendamento`/`cancelar_agendamento` revalidam o pedido e gravam uma **ação pendente**
   (`ai_pending_actions`) com payload canônico, hash SHA-256 e validade de 10 minutos. Uma nova proposta
   na mesma conversa expira as anteriores.
2. A interface mostra um cartão com o **resumo montado pelo servidor**, não pelo texto do modelo.
3. Só o clique do próprio cliente (`POST …/actions/{id}/confirm`) executa a ação. O servidor confere o dono,
   a conversa, o status, a validade e o hash, e então executa pelas regras normais: disponibilidade, trava por
   profissional, prazo e idempotência com a chave `ai-{ação}`.
4. O resultado entra no histórico como **evento do sistema**, e o modelo só o considera concluído a partir dele.

## Limites e custos

Rate limit por usuário, teto mensal de tokens por negócio (`ai_usage`), mensagem de até 1.000 caracteres,
até 80 mensagens por conversa, uma mensagem por vez por conversa (trava `busy_until`), até 6 iterações de
ferramentas por mensagem, timeout de 60 s com 2 novas tentativas do SDK. Nenhuma transação de banco fica
aberta durante a chamada ao modelo.

## Testes

`AssistantIT` usa ferramentas e banco reais com um provedor roteirizado, inclusive cenários em que o
"modelo" tenta algo indevido. `AnthropicProviderTest` cobre a conversão para o SDK sem rede.
`LiveAnthropicIT` testa a API real e só roda quando há chave e `-Dai.live=true`.
