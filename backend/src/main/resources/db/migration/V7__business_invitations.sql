-- =============================================================
-- V7 — Convites para membros do negócio
--
-- Um administrador nunca "adiciona um usuário pelo e-mail" (isso revelaria
-- quais e-mails têm conta). Ele envia um CONVITE; a resposta é sempre a
-- mesma, e só o dono do e-mail convidado, autenticado, pode aceitá-lo.
-- =============================================================

CREATE TABLE business_invitations (
    id              uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id     uuid         NOT NULL REFERENCES businesses (id) ON DELETE CASCADE,
    email           citext       NOT NULL,
    role            varchar(20)  NOT NULL,
    professional_id uuid,
    token_hash      char(64)     NOT NULL,
    invited_by      uuid         REFERENCES users (id) ON DELETE SET NULL,
    expires_at      timestamptz  NOT NULL,
    accepted_at     timestamptz,
    accepted_by     uuid         REFERENCES users (id) ON DELETE SET NULL,
    revoked_at      timestamptz,
    created_at      timestamptz  NOT NULL DEFAULT now(),

    CONSTRAINT uq_invitation_hash  UNIQUE (token_hash),
    CONSTRAINT ck_invitation_hash  CHECK (token_hash ~ '^[0-9a-f]{64}$'),
    CONSTRAINT ck_invitation_role  CHECK (role IN ('ADMIN', 'PROFESSIONAL')),
    -- Só convites de profissional podem vincular um perfil de profissional.
    CONSTRAINT ck_invitation_prof  CHECK (role = 'PROFESSIONAL' OR professional_id IS NULL),
    CONSTRAINT fk_invitation_professional FOREIGN KEY (professional_id, business_id)
        REFERENCES professionals (id, business_id) ON DELETE CASCADE
);
CREATE INDEX ix_invitations_business ON business_invitations (business_id, created_at DESC);

-- Busca pública por nome/cidade (somente negócios ativos).
CREATE INDEX ix_businesses_public ON businesses (status, lower(name));
CREATE INDEX ix_professionals_business ON professionals (business_id);
CREATE INDEX ix_services_business ON services (business_id);
