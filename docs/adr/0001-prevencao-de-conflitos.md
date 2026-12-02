# ADR-0001 — Prevenção de reservas sobrepostas

**Status:** aceito (Etapa 1)

## Contexto
Duas pessoas podem tentar reservar o mesmo profissional, no mesmo horário, ao mesmo tempo.
Uma consulta de disponibilidade seguida de INSERT não é atômica: ambas as transações podem
"ver" o horário livre.

## Decisão
Três camadas:

1. **Banco (garantia final):** `EXCLUDE USING gist (professional_id WITH =, tstzrange(starts_at, occupied_until, '[)') WITH &&) WHERE (status <> 'CANCELLED')`.
   O intervalo é semiaberto: um atendimento que termina às 15h não conflita com outro que começa às 15h.
   `occupied_until` inclui o buffer do serviço.
2. **Aplicação:** a criação roda em transação, faz `SELECT ... FOR UPDATE` na linha do profissional
   (serializando reservas e bloqueios daquele profissional) e revalida expediente, bloqueios e antecedência.
   A violação `23P01` é convertida em **HTTP 409** com alternativas reais.
3. **Idempotência:** header `Idempotency-Key` + tabela `idempotency_keys` (mesma chave e corpo → mesma resposta;
   mesma chave com corpo diferente → 422).

## Consequências
- Correção garantida mesmo com bugs na camada de aplicação ou múltiplas instâncias.
- Exige PostgreSQL real nos testes (Testcontainers), pois H2 não suporta `btree_gist`.
- Agendamentos nunca são apagados (o papel do app não tem DELETE); cancelar libera o intervalo.
