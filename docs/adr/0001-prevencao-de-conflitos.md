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

## Implementação (Etapa 4)

| Camada | Onde |
|---|---|
| Regra única de disponibilidade (consulta **e** revalidação) | `scheduling/availability/SlotCalculator` (função pura) |
| Trava por profissional (`SELECT ... FOR UPDATE`) | `ProfessionalRepository.lockByIdAndBusinessId`, usada por reserva, remarcação e bloqueio |
| Revalidação após a trava, lendo dados confirmados | `AppointmentService.book/reschedule` |
| Garantia final no banco | `ex_appt_no_overlap` (23P01 → HTTP 409 `SLOT_UNAVAILABLE`) |
| Idempotência na mesma transação da reserva | `IdempotencyService` (`INSERT ... ON CONFLICT DO NOTHING`) |
| Alternativas reais no 409 | `BookingFacade` (nova transação de leitura) |

No modo "primeiro profissional disponível" os candidatos são travados em ordem de id, a mesma em
todas as transações, o que evita deadlocks. Na remarcação, o profissional atual e o novo também
são travados em ordem de id.

**Verificação:** `BookingConcurrencyIT`. São 2 e 12 clientes no mesmo horário, sobreposição parcial
(10:00 × 10:30) e "primeiro disponível" com 2 profissionais e 6 clientes, além da mesma
Idempotency-Key em 5 requisições simultâneas. Em todos os casos o teste confere a quantidade exata
de reservas, a ausência de qualquer par sobreposto no banco e a coerência do histórico.
