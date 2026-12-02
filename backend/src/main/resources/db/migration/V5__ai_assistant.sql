-- =============================================================
-- V5 — Assistente de IA: conversas, ações pendentes de confirmação e consumo
-- =============================================================

-- Uma conversa pertence a UM usuário e a UM negócio; o contexto nunca é
-- compartilhado entre usuários.
CREATE TABLE conversations (
    id          uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     uuid         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    business_id uuid         NOT NULL REFERENCES businesses (id) ON DELETE CASCADE,
    kind        varchar(20)  NOT NULL,
    title       varchar(120),
    created_at  timestamptz  NOT NULL DEFAULT now(),
    updated_at  timestamptz  NOT NULL DEFAULT now(),

    CONSTRAINT uq_conversations_tenant UNIQUE (id, user_id),
    CONSTRAINT ck_conversations_kind   CHECK (kind IN ('CUSTOMER', 'ANALYTICS'))
);
CREATE INDEX ix_conversations_user ON conversations (user_id, updated_at DESC);

CREATE TABLE conversation_messages (
    id              bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    conversation_id uuid         NOT NULL REFERENCES conversations (id) ON DELETE CASCADE,
    role            varchar(20)  NOT NULL,
    content         text,
    -- chamadas/resultados de ferramentas no formato neutro do provedor
    tool_payload    jsonb,
    input_tokens    integer      NOT NULL DEFAULT 0,
    output_tokens   integer      NOT NULL DEFAULT 0,
    created_at      timestamptz  NOT NULL DEFAULT now(),

    CONSTRAINT ck_cm_role    CHECK (role IN ('USER', 'ASSISTANT', 'TOOL')),
    CONSTRAINT ck_cm_content CHECK (content IS NULL OR char_length(content) <= 20000),
    CONSTRAINT ck_cm_tokens  CHECK (input_tokens >= 0 AND output_tokens >= 0)
);
CREATE INDEX ix_cm_conversation ON conversation_messages (conversation_id, id);

-- Ações propostas pela IA. NADA é executado pelo modelo: a proposta fica
-- pendente, vinculada ao hash do payload exato, e só é executada quando o
-- próprio usuário confirma pela interface. O backend revalida tudo.
CREATE TABLE ai_pending_actions (
    id                uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    conversation_id   uuid        NOT NULL,
    user_id           uuid        NOT NULL,
    business_id       uuid        NOT NULL REFERENCES businesses (id) ON DELETE CASCADE,
    action_type       varchar(30) NOT NULL,
    payload           jsonb       NOT NULL,
    payload_hash      char(64)    NOT NULL,
    status            varchar(20) NOT NULL DEFAULT 'PENDING',
    expires_at        timestamptz NOT NULL,
    created_at        timestamptz NOT NULL DEFAULT now(),
    resolved_at       timestamptz,
    appointment_id    uuid        REFERENCES appointments (id),

    CONSTRAINT fk_pa_conversation FOREIGN KEY (conversation_id, user_id)
        REFERENCES conversations (id, user_id) ON DELETE CASCADE,
    CONSTRAINT ck_pa_type   CHECK (action_type IN ('CREATE_APPOINTMENT', 'CANCEL_APPOINTMENT')),
    CONSTRAINT ck_pa_status CHECK (status IN ('PENDING', 'EXECUTED', 'EXPIRED', 'REJECTED', 'FAILED')),
    CONSTRAINT ck_pa_hash   CHECK (payload_hash ~ '^[0-9a-f]{64}$')
);
CREATE INDEX ix_pa_user_status ON ai_pending_actions (user_id, status);

-- Consumo mensal de tokens por negócio (controle de custos).
CREATE TABLE ai_usage (
    business_id   uuid    NOT NULL REFERENCES businesses (id) ON DELETE CASCADE,
    period_month  date    NOT NULL,
    input_tokens  bigint  NOT NULL DEFAULT 0,
    output_tokens bigint  NOT NULL DEFAULT 0,
    requests      integer NOT NULL DEFAULT 0,

    PRIMARY KEY (business_id, period_month),
    CONSTRAINT ck_usage_month CHECK (period_month = date_trunc('month', period_month)::date)
);
