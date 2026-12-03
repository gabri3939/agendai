# ADR-0003 — Isolamento entre negócios (multi-tenant) e Row-Level Security

**Status:** aceito (Etapa 3)

## Contexto
Vários negócios compartilham o mesmo banco e as mesmas tabelas. Um administrador,
profissional ou cliente nunca pode acessar dados de outro negócio sem autorização.
A especificação pede avaliar Row-Level Security (RLS) do PostgreSQL.

## Decisão
Isolamento em **quatro camadas**, sem RLS por enquanto:

1. **Identidade só do token.** O usuário vem do JWT validado e da sessão ativa no banco.
   Nenhum `userId` do corpo ou da URL decide identidade.
2. **Política explícita por operação (`BusinessAccess`).** Cada operação de gestão verifica
   o vínculo (`business_members`) e o papel **naquele** negócio. Quem não é membro recebe
   **404**, com o mesmo código e mensagem de um negócio inexistente, então a existência não
   é revelada. Membro sem o papel exigido recebe 403. Profissional só altera o **próprio**
   perfil, expediente e serviços.
3. **Busca de recursos sempre com o negócio.** `findByIdAndBusinessId(...)`: um id de outro
   negócio no caminho do meu negócio simplesmente não existe (anti-BOLA).
4. **Banco.** FKs compostas `(id, business_id)` impedem, mesmo com bug na aplicação,
   vincular serviço, profissional, expediente, bloqueio ou agendamento de negócios diferentes.

Tudo isso é coberto pela matriz de testes `TenantIsolationIT` (clientes, admin de outro
negócio, profissional; ids cruzados; desvio por campo extra no corpo; remoção de membro).

## Por que não RLS agora
- O mesmo usuário atua em **vários negócios** e em **papéis diferentes** (cliente em um,
  profissional em outro). A vitrine pública e o histórico do cliente cruzam negócios por natureza.
  As políticas de RLS precisariam de vários "modos" de contexto e ficariam tão complexas quanto
  a camada de aplicação que deveriam proteger.
- RLS depende de definir o contexto (`set_config('app.business_id', ..., true)`) em **toda**
  transação. Um esquecimento falha de forma silenciosa (zero linhas) ou exige `BYPASSRLS`, o que
  enfraquece o modelo.
- As FKs compostas já oferecem garantia **no banco** para o risco mais grave (dados de um negócio
  referenciando outro), sem custo por consulta.

## Consequências e evolução
- Toda nova consulta de gestão deve passar por `BusinessAccess` e filtrar por `business_id`.
  Revisão de código e os testes de isolamento são o controle.
- Se o produto evoluir para isolamento contratual forte (ex.: clientes corporativos), o caminho é:
  RLS nas tabelas de gestão (`services`, `professionals`, `schedule_blocks`) com contexto definido
  por um `TransactionSynchronization` e um papel de banco separado para a vitrine pública.
