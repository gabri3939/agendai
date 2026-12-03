-- =============================================================
-- DADOS DE DEMONSTRAÇÃO, somente para desenvolvimento local.
-- Preenche os últimos 30 dias de UM negócio com atendimentos passados
-- (concluídos, cancelados e faltas), para visualizar o dashboard.
--
-- Uso (troque o slug se quiser):
--   docker compose exec -T postgres psql -U postgres -d agendai \
--     -v slug=barbearia-do-centro -f - < infra/dev/demo-data.sql
--
-- Idempotente: remove antes os atendimentos marcados como demonstração.
-- =============================================================
\set ON_ERROR_STOP on
SET search_path = agendai, public;

BEGIN;

-- Contexto: negócio, um cliente qualquer, profissionais e serviços ativos.
-- Cliente opcional: -v customer=email@exemplo.com (padrão: o usuário mais antigo).
\if :{?customer}
\else
\set customer ''
\endif
CREATE TEMP TABLE demo_ctx AS
SELECT b.id AS business_id, b.timezone,
       COALESCE((SELECT id FROM users WHERE email = :'customer'),
                (SELECT id FROM users ORDER BY created_at LIMIT 1)) AS customer_id
  FROM businesses b WHERE b.slug = :'slug';

DO $$ BEGIN
  IF NOT EXISTS (SELECT 1 FROM demo_ctx) THEN RAISE EXCEPTION 'Negócio não encontrado'; END IF;
END $$;

-- Remove a demonstração anterior (identificada pela observação). O histórico
-- é imutável para a aplicação; aqui o gatilho é desligado SÓ nesta transação
-- de desenvolvimento, e só para apagar linhas de demonstração.
ALTER TABLE appointment_history DISABLE TRIGGER trg_appointment_history_immutable;
DELETE FROM appointment_history WHERE appointment_id IN
  (SELECT id FROM appointments WHERE customer_notes = '[demo]');
ALTER TABLE appointment_history ENABLE TRIGGER trg_appointment_history_immutable;
DELETE FROM appointments WHERE customer_notes = '[demo]';

-- Gera até 7 atendimentos por dia útil (menos no sábado), em horários
-- distintos por profissional, com escolha pseudoaleatória determinística.
INSERT INTO appointments (business_id, professional_id, service_id, customer_id, starts_at, ends_at,
                          occupied_until, service_name, price_cents, duration_minutes, buffer_minutes,
                          status, customer_notes, cancelled_at, created_at, updated_at)
SELECT c.business_id, pr.id, s.id, c.customer_id,
       start_at, start_at + make_interval(mins => s.duration_minutes),
       start_at + make_interval(mins => s.duration_minutes + s.buffer_minutes),
       s.name, s.price_cents, s.duration_minutes, s.buffer_minutes,
       CASE WHEN r < 0.12 THEN 'CANCELLED' WHEN r < 0.17 THEN 'NO_SHOW' ELSE 'COMPLETED' END,
       '[demo]',
       CASE WHEN r < 0.12 THEN start_at - interval '1 day' END,
       start_at - interval '3 days', start_at - interval '3 days'
  FROM demo_ctx c
  CROSS JOIN generate_series(1, 30) AS d(day_offset)
  CROSS JOIN generate_series(9, 17) AS h(hour)
  JOIN LATERAL (SELECT id FROM professionals WHERE business_id = c.business_id AND active ORDER BY name LIMIT 1) pr ON true
  JOIN LATERAL (
        SELECT * FROM services WHERE business_id = c.business_id AND active ORDER BY name
        OFFSET (abs(hashtext(d.day_offset::text || h.hour::text)) % greatest(1, (SELECT count(*) FROM services WHERE business_id = c.business_id AND active)))
        LIMIT 1) s ON true
  CROSS JOIN LATERAL (SELECT ((current_date - d.day_offset)::timestamp + make_interval(hours => h.hour)) AT TIME ZONE c.timezone AS start_at) t
  CROSS JOIN LATERAL (SELECT (abs(hashtext('st' || d.day_offset || '-' || h.hour)) % 1000) / 1000.0 AS r) rr
 WHERE extract(isodow FROM current_date - d.day_offset) BETWEEN 1 AND 6
   -- mais movimento à tarde e nas sextas/sábados
   AND (abs(hashtext('on' || d.day_offset || '-' || h.hour)) % 100) <
       CASE WHEN h.hour >= 14 THEN 70 ELSE 45 END
       + CASE WHEN extract(isodow FROM current_date - d.day_offset) IN (5, 6) THEN 15 ELSE 0 END;

-- Histórico coerente para cada atendimento de demonstração.
INSERT INTO appointment_history (appointment_id, business_id, actor_source, action, to_status, details, created_at)
SELECT id, business_id, 'SYSTEM', 'CREATED', 'CONFIRMED', '{"demo": true}', created_at
  FROM appointments WHERE customer_notes = '[demo]';

SELECT count(*) AS atendimentos_demo,
       count(*) FILTER (WHERE status = 'CANCELLED') AS cancelados,
       count(*) FILTER (WHERE status = 'NO_SHOW') AS faltas
  FROM appointments WHERE customer_notes = '[demo]';

COMMIT;
