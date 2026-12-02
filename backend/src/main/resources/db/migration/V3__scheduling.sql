-- =============================================================
-- V3 — Bloqueios, agendamentos e histórico
--
-- Garantia final contra reservas sobrepostas:
--   restrição de EXCLUSÃO (btree_gist) sobre o intervalo ocupado
--   [starts_at, occupied_until) por profissional. Mesmo que duas transações
--   concorrentes passem pela validação da aplicação, o PostgreSQL só aceita
--   uma delas (SQLSTATE 23P01 para a outra).
-- =============================================================

CREATE TABLE schedule_blocks (
    id              uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id     uuid         NOT NULL,
    professional_id uuid         NOT NULL,
    starts_at       timestamptz  NOT NULL,
    ends_at         timestamptz  NOT NULL,
    reason          varchar(200),
    created_by      uuid         REFERENCES users (id) ON DELETE SET NULL,
    created_at      timestamptz  NOT NULL DEFAULT now(),

    CONSTRAINT fk_blocks_professional FOREIGN KEY (professional_id, business_id)
        REFERENCES professionals (id, business_id) ON DELETE CASCADE,
    CONSTRAINT ck_blocks_range CHECK (ends_at > starts_at),
    CONSTRAINT ex_blocks_overlap EXCLUDE USING gist (
        professional_id WITH =,
        tstzrange(starts_at, ends_at, '[)') WITH &&
    )
);

CREATE TABLE appointments (
    id                    uuid          PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id           uuid          NOT NULL,
    professional_id       uuid          NOT NULL,
    service_id            uuid          NOT NULL,
    customer_id           uuid          NOT NULL REFERENCES users (id),
    starts_at             timestamptz   NOT NULL,
    ends_at               timestamptz   NOT NULL,
    -- fim do atendimento + intervalo adicional do serviço (buffer)
    occupied_until        timestamptz   NOT NULL,
    -- Snapshot do serviço no momento da reserva: preço e duração são
    -- definidos pelo negócio e nunca recebidos do cliente.
    service_name          varchar(120)  NOT NULL,
    price_cents           integer       NOT NULL,
    duration_minutes      integer       NOT NULL,
    buffer_minutes        integer       NOT NULL,
    status                varchar(20)   NOT NULL DEFAULT 'CONFIRMED',
    customer_notes        varchar(500),
    cancelled_at          timestamptz,
    cancelled_by          uuid          REFERENCES users (id),
    cancel_reason         varchar(300),
    created_at            timestamptz   NOT NULL DEFAULT now(),
    updated_at            timestamptz   NOT NULL DEFAULT now(),
    version               bigint        NOT NULL DEFAULT 0,

    CONSTRAINT fk_appt_professional FOREIGN KEY (professional_id, business_id)
        REFERENCES professionals (id, business_id),
    CONSTRAINT fk_appt_service FOREIGN KEY (service_id, business_id)
        REFERENCES services (id, business_id),
    CONSTRAINT ck_appt_status   CHECK (status IN ('PENDING', 'CONFIRMED', 'CANCELLED', 'COMPLETED', 'NO_SHOW')),
    CONSTRAINT ck_appt_price    CHECK (price_cents >= 0),
    CONSTRAINT ck_appt_duration CHECK (duration_minutes BETWEEN 5 AND 600),
    CONSTRAINT ck_appt_buffer   CHECK (buffer_minutes BETWEEN 0 AND 240),
    -- Coerência dos instantes com a duração do snapshot.
    CONSTRAINT ck_appt_ends     CHECK (ends_at = starts_at + make_interval(mins => duration_minutes)),
    CONSTRAINT ck_appt_occupied CHECK (occupied_until = ends_at + make_interval(mins => buffer_minutes)),
    CONSTRAINT ck_appt_cancel   CHECK ((status = 'CANCELLED') = (cancelled_at IS NOT NULL)),
    -- Nenhum par de agendamentos ativos do mesmo profissional pode se sobrepor.
    CONSTRAINT ex_appt_no_overlap EXCLUDE USING gist (
        professional_id WITH =,
        tstzrange(starts_at, occupied_until, '[)') WITH &&
    ) WHERE (status <> 'CANCELLED')
);

CREATE INDEX ix_appt_customer     ON appointments (customer_id, starts_at DESC);
CREATE INDEX ix_appt_business     ON appointments (business_id, starts_at);
CREATE INDEX ix_appt_professional ON appointments (professional_id, starts_at);

-- Histórico de alterações: append-only.
CREATE TABLE appointment_history (
    id             bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    appointment_id uuid         NOT NULL REFERENCES appointments (id),
    business_id    uuid         NOT NULL REFERENCES businesses (id),
    actor_user_id  uuid         REFERENCES users (id),
    actor_source   varchar(20)  NOT NULL DEFAULT 'WEB',
    action         varchar(30)  NOT NULL,
    from_status    varchar(20),
    to_status      varchar(20),
    details        jsonb        NOT NULL DEFAULT '{}'::jsonb,
    created_at     timestamptz  NOT NULL DEFAULT now(),

    CONSTRAINT ck_ah_action CHECK (action IN ('CREATED', 'CONFIRMED', 'CANCELLED', 'RESCHEDULED', 'COMPLETED', 'NO_SHOW')),
    CONSTRAINT ck_ah_source CHECK (actor_source IN ('WEB', 'AI_ASSISTANT', 'SYSTEM'))
);
CREATE INDEX ix_ah_appointment ON appointment_history (appointment_id, created_at);

-- Privilégio mínimo para o usuário da aplicação:
--  * agendamentos nunca são apagados (apenas cancelados);
--  * o histórico não pode ser alterado nem removido.
REVOKE DELETE, TRUNCATE ON appointments FROM "${appRole}";
REVOKE UPDATE, DELETE, TRUNCATE ON appointment_history FROM "${appRole}";

-- Defesa em profundidade: mesmo um papel com privilégio indevido não altera o histórico.
CREATE FUNCTION forbid_history_mutation() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'appointment_history é somente inserção (append-only)'
        USING ERRCODE = 'insufficient_privilege';
END;
$$;

CREATE TRIGGER trg_appointment_history_immutable
    BEFORE UPDATE OR DELETE ON appointment_history
    FOR EACH ROW EXECUTE FUNCTION forbid_history_mutation();
