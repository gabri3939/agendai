-- =============================================================
-- V8 — Assistente: eventos do sistema na conversa e índices
--
-- EVENT: registro escrito pelo SERVIDOR (ex.: "o cliente confirmou a ação X;
-- resultado: agendamento criado"). Nunca vem do usuário nem do modelo, e é
-- apresentado ao modelo como informação do sistema.
-- =============================================================

ALTER TABLE conversation_messages DROP CONSTRAINT ck_cm_role;
ALTER TABLE conversation_messages ADD CONSTRAINT ck_cm_role
    CHECK (role IN ('USER', 'ASSISTANT', 'TOOL', 'EVENT'));

-- Uma mensagem por vez em cada conversa (o histórico precisa ser sequencial).
-- Trava com prazo: se o processo cair, ela expira sozinha.
ALTER TABLE conversations ADD COLUMN busy_until timestamptz;

-- Ações pendentes por conversa (para expirar as anteriores ao criar uma nova).
CREATE INDEX ix_pa_conversation_status ON ai_pending_actions (conversation_id, status);

-- Consumo de IA por período (controle de custos).
CREATE INDEX ix_cm_created ON conversation_messages (created_at);
