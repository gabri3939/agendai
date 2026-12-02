-- =============================================================
-- V4 — Sessões, recuperação de senha, idempotência e eventos de segurança
-- Tokens nunca são armazenados em claro: apenas o hash SHA-256 (hex).
-- =============================================================

-- Refresh tokens com rotação. Todos os tokens de uma sessão compartilham
-- family_id; se um token já rotacionado for reapresentado (indício de roubo),
-- a família inteira é revogada.
CREATE TABLE refresh_tokens (
    id          uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     uuid         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    family_id   uuid         NOT NULL,
    token_hash  char(64)     NOT NULL,
    expires_at  timestamptz  NOT NULL,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    revoked_at  timestamptz,
    replaced_by uuid         REFERENCES refresh_tokens (id),
    user_agent  varchar(255),

    CONSTRAINT uq_refresh_hash UNIQUE (token_hash),
    CONSTRAINT ck_refresh_hash CHECK (token_hash ~ '^[0-9a-f]{64}$')
);
CREATE INDEX ix_refresh_user   ON refresh_tokens (user_id);
CREATE INDEX ix_refresh_family ON refresh_tokens (family_id);

-- Recuperação de senha: aleatório, uso único, expiração curta.
CREATE TABLE password_reset_tokens (
    id         uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id    uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash char(64)    NOT NULL,
    expires_at timestamptz NOT NULL,
    used_at    timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),

    CONSTRAINT uq_reset_hash UNIQUE (token_hash),
    CONSTRAINT ck_reset_hash CHECK (token_hash ~ '^[0-9a-f]{64}$')
);
CREATE INDEX ix_reset_user ON password_reset_tokens (user_id);

-- Idempotência de operações críticas (ex.: criar agendamento).
-- A mesma chave com corpo diferente é rejeitada (request_hash).
CREATE TABLE idempotency_keys (
    user_id         uuid         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    idem_key        varchar(100) NOT NULL,
    operation       varchar(50)  NOT NULL,
    request_hash    char(64)     NOT NULL,
    response_status integer,
    response_body   jsonb,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    expires_at      timestamptz  NOT NULL,

    PRIMARY KEY (user_id, idem_key),
    CONSTRAINT ck_idem_key CHECK (idem_key ~ '^[A-Za-z0-9_-]{8,100}$')
);
CREATE INDEX ix_idem_expires ON idempotency_keys (expires_at);

-- Trilha de auditoria de segurança (login falho, reuso de refresh, acesso negado...).
CREATE TABLE security_events (
    id          bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    event_type  varchar(50) NOT NULL,
    user_id     uuid        REFERENCES users (id) ON DELETE SET NULL,
    ip_address  inet,
    details     jsonb       NOT NULL DEFAULT '{}'::jsonb,
    created_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX ix_secevents_type_time ON security_events (event_type, created_at DESC);
CREATE INDEX ix_secevents_user      ON security_events (user_id, created_at DESC);

REVOKE UPDATE, DELETE, TRUNCATE ON security_events FROM "${appRole}";
