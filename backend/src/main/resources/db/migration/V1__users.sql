-- =============================================================
-- V1 — Usuários
-- Todas as datas são timestamptz (instante absoluto, armazenado em UTC).
-- =============================================================

CREATE TABLE users (
    id                  uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    email               citext       NOT NULL,
    password_hash       varchar(255) NOT NULL,
    full_name           varchar(120) NOT NULL,
    phone               varchar(20),
    status              varchar(20)  NOT NULL DEFAULT 'ACTIVE',
    failed_login_count  integer      NOT NULL DEFAULT 0,
    locked_until        timestamptz,
    password_changed_at timestamptz  NOT NULL DEFAULT now(),
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now(),
    version             bigint       NOT NULL DEFAULT 0,

    CONSTRAINT uq_users_email          UNIQUE (email),
    CONSTRAINT ck_users_email_len      CHECK (char_length(email) BETWEEN 3 AND 254),
    CONSTRAINT ck_users_email_format   CHECK (email ~ '^[^@\s]+@[^@\s]+\.[^@\s]+$'),
    CONSTRAINT ck_users_name_len       CHECK (char_length(btrim(full_name)) BETWEEN 2 AND 120),
    CONSTRAINT ck_users_phone_format   CHECK (phone IS NULL OR phone ~ '^\+?[0-9]{8,15}$'),
    CONSTRAINT ck_users_status         CHECK (status IN ('ACTIVE', 'DISABLED')),
    CONSTRAINT ck_users_failed_logins  CHECK (failed_login_count >= 0)
);

COMMENT ON TABLE users IS 'Conta de pessoa. Papéis em negócios ficam em business_members; todo usuário pode agendar como cliente.';
