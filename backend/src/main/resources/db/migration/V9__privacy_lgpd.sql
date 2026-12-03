-- LGPD: aceite dos termos, exclusão (anonimização) de conta e canal de contato.

ALTER TABLE users DROP CONSTRAINT ck_users_status;
ALTER TABLE users ADD CONSTRAINT ck_users_status
    CHECK (status IN ('PENDING_VERIFICATION', 'ACTIVE', 'DISABLED', 'DELETED'));

ALTER TABLE users
    ADD COLUMN terms_accepted_at timestamptz,
    ADD COLUMN terms_version     varchar(20),
    ADD COLUMN deleted_at        timestamptz;

ALTER TABLE users ADD CONSTRAINT ck_users_deleted
    CHECK ((status = 'DELETED') = (deleted_at IS NOT NULL));

-- Mensagens do canal de contato (dúvidas, suporte e pedidos do titular).
-- Não guarda IP nem user agent: o limite de envio é feito em memória.
CREATE TABLE contact_messages (
    id         uuid          PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id    uuid          REFERENCES users (id),
    name       varchar(120)  NOT NULL,
    email      citext        NOT NULL,
    subject    varchar(30)   NOT NULL,
    message    varchar(2000) NOT NULL,
    status     varchar(20)   NOT NULL DEFAULT 'OPEN',
    created_at timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT ck_contact_subject CHECK (subject IN ('DUVIDA', 'SUPORTE', 'PRIVACIDADE', 'DIREITOS_TITULAR', 'OUTRO')),
    CONSTRAINT ck_contact_status  CHECK (status IN ('OPEN', 'ANSWERED', 'CLOSED')),
    CONSTRAINT ck_contact_name    CHECK (char_length(btrim(name)) BETWEEN 2 AND 120),
    CONSTRAINT ck_contact_message CHECK (char_length(btrim(message)) BETWEEN 10 AND 2000)
);
CREATE INDEX ix_contact_created ON contact_messages (created_at DESC);
REVOKE DELETE, TRUNCATE ON contact_messages FROM "${appRole}";

-- Correção de menor privilégio: o histórico do Flyway é do migrator.
-- A aplicação não precisa ler nem alterar essa tabela.
REVOKE ALL ON flyway_schema_history FROM "${appRole}";
