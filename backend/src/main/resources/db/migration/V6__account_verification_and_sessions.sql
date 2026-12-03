-- =============================================================
-- V6 — Verificação de e-mail e sessões
--
-- Cadastro sem enumeração de contas: a resposta é sempre a mesma; a conta
-- nasce PENDING_VERIFICATION e só é ativada pelo link enviado ao e-mail.
-- =============================================================

ALTER TABLE users DROP CONSTRAINT ck_users_status;
ALTER TABLE users ADD CONSTRAINT ck_users_status
    CHECK (status IN ('PENDING_VERIFICATION', 'ACTIVE', 'DISABLED'));
ALTER TABLE users ALTER COLUMN status SET DEFAULT 'PENDING_VERIFICATION';

CREATE TABLE email_verification_tokens (
    id         uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id    uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash char(64)    NOT NULL,
    expires_at timestamptz NOT NULL,
    used_at    timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),

    CONSTRAINT uq_verify_hash UNIQUE (token_hash),
    CONSTRAINT ck_verify_hash CHECK (token_hash ~ '^[0-9a-f]{64}$')
);
CREATE INDEX ix_verify_user ON email_verification_tokens (user_id);

-- Uma "sessão" é uma família de refresh tokens. session_started_at permite
-- impor um tempo de vida ABSOLUTO à sessão, além da expiração de cada token.
ALTER TABLE refresh_tokens
    ADD COLUMN session_started_at timestamptz NOT NULL DEFAULT now();

-- A trilha de auditoria é gravada em transação própria (para sobreviver a
-- rollbacks) e deve sobreviver à exclusão de usuários: sem FK para users.
ALTER TABLE security_events DROP CONSTRAINT security_events_user_id_fkey;

-- Consulta frequente: "a sessão (família) ainda está ativa?"
CREATE INDEX ix_refresh_family_active ON refresh_tokens (family_id)
    WHERE revoked_at IS NULL;
