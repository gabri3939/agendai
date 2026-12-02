-- =============================================================
-- V2 — Negócios, membros, configurações, horários, profissionais e serviços
--
-- Isolamento entre negócios (multi-tenant):
--   Toda tabela de negócio carrega business_id. As tabelas filhas
--   referenciam (id, business_id) por FK COMPOSTA, de modo que o próprio
--   banco recusa, por exemplo, vincular um serviço do negócio A a um
--   profissional do negócio B — mesmo que exista um bug na aplicação.
-- =============================================================

CREATE TABLE businesses (
    id             uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    slug           citext       NOT NULL,
    name           varchar(120) NOT NULL,
    description    varchar(2000),
    category       varchar(30)  NOT NULL,
    phone          varchar(20),
    address_street varchar(160),
    address_number varchar(20),
    address_extra  varchar(80),
    district       varchar(80),
    city           varchar(80),
    state          char(2),
    postal_code    varchar(9),
    timezone       varchar(64)  NOT NULL DEFAULT 'America/Sao_Paulo',
    status         varchar(20)  NOT NULL DEFAULT 'ACTIVE',
    created_at     timestamptz  NOT NULL DEFAULT now(),
    updated_at     timestamptz  NOT NULL DEFAULT now(),
    version        bigint       NOT NULL DEFAULT 0,

    CONSTRAINT uq_businesses_slug      UNIQUE (slug),
    CONSTRAINT ck_businesses_slug      CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$' AND char_length(slug) BETWEEN 3 AND 60),
    CONSTRAINT ck_businesses_name      CHECK (char_length(btrim(name)) BETWEEN 2 AND 120),
    CONSTRAINT ck_businesses_category  CHECK (category IN ('BARBERSHOP', 'BEAUTY_SALON', 'CLINIC', 'AESTHETICS', 'WELLNESS', 'FREELANCER', 'OTHER')),
    CONSTRAINT ck_businesses_phone     CHECK (phone IS NULL OR phone ~ '^\+?[0-9]{8,15}$'),
    CONSTRAINT ck_businesses_state     CHECK (state IS NULL OR state ~ '^[A-Z]{2}$'),
    CONSTRAINT ck_businesses_cep       CHECK (postal_code IS NULL OR postal_code ~ '^[0-9]{5}-?[0-9]{3}$'),
    CONSTRAINT ck_businesses_status    CHECK (status IN ('ACTIVE', 'PAUSED', 'CLOSED'))
);

-- Vínculo usuário ↔ negócio. O papel é POR NEGÓCIO, nunca global.
CREATE TABLE business_members (
    business_id uuid        NOT NULL REFERENCES businesses (id) ON DELETE CASCADE,
    user_id     uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    role        varchar(20) NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now(),

    PRIMARY KEY (business_id, user_id),
    CONSTRAINT ck_business_members_role CHECK (role IN ('ADMIN', 'PROFESSIONAL'))
);
CREATE INDEX ix_business_members_user ON business_members (user_id);

CREATE TABLE business_settings (
    business_id             uuid        PRIMARY KEY REFERENCES businesses (id) ON DELETE CASCADE,
    min_advance_minutes     integer     NOT NULL DEFAULT 60,
    max_advance_days        integer     NOT NULL DEFAULT 60,
    cancel_deadline_minutes integer     NOT NULL DEFAULT 120,
    slot_step_minutes       integer     NOT NULL DEFAULT 15,
    updated_at              timestamptz NOT NULL DEFAULT now(),

    CONSTRAINT ck_settings_min_advance CHECK (min_advance_minutes BETWEEN 0 AND 10080),
    CONSTRAINT ck_settings_max_advance CHECK (max_advance_days BETWEEN 1 AND 365),
    CONSTRAINT ck_settings_cancel      CHECK (cancel_deadline_minutes BETWEEN 0 AND 10080),
    CONSTRAINT ck_settings_step        CHECK (slot_step_minutes IN (5, 10, 15, 20, 30, 60))
);

-- Horário de funcionamento: hora LOCAL do negócio (businesses.timezone).
-- day_of_week segue ISO-8601: 1 = segunda ... 7 = domingo.
-- Várias faixas por dia são permitidas, mas não podem se sobrepor.
CREATE TABLE business_working_hours (
    id          uuid     PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id uuid     NOT NULL REFERENCES businesses (id) ON DELETE CASCADE,
    day_of_week smallint NOT NULL,
    opens_at    time     NOT NULL,
    closes_at   time     NOT NULL,

    CONSTRAINT ck_bwh_dow   CHECK (day_of_week BETWEEN 1 AND 7),
    CONSTRAINT ck_bwh_range CHECK (closes_at > opens_at),
    CONSTRAINT ex_bwh_overlap EXCLUDE USING gist (
        business_id WITH =,
        day_of_week WITH =,
        tsrange(DATE '2000-01-01' + opens_at, DATE '2000-01-01' + closes_at, '[)') WITH &&
    )
);

CREATE TABLE professionals (
    id          uuid          PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id uuid          NOT NULL REFERENCES businesses (id) ON DELETE CASCADE,
    user_id     uuid          REFERENCES users (id) ON DELETE SET NULL,
    name        varchar(120)  NOT NULL,
    specialty   varchar(120),
    bio         varchar(1000),
    active      boolean       NOT NULL DEFAULT true,
    created_at  timestamptz   NOT NULL DEFAULT now(),
    updated_at  timestamptz   NOT NULL DEFAULT now(),
    version     bigint        NOT NULL DEFAULT 0,

    CONSTRAINT uq_professionals_tenant UNIQUE (id, business_id),
    CONSTRAINT uq_professionals_user   UNIQUE (business_id, user_id),
    CONSTRAINT ck_professionals_name   CHECK (char_length(btrim(name)) BETWEEN 2 AND 120)
);

CREATE TABLE services (
    id               uuid          PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id      uuid          NOT NULL REFERENCES businesses (id) ON DELETE CASCADE,
    name             varchar(120)  NOT NULL,
    description      varchar(1000),
    category         varchar(60),
    price_cents      integer       NOT NULL,
    duration_minutes integer       NOT NULL,
    buffer_minutes   integer       NOT NULL DEFAULT 0,
    active           boolean       NOT NULL DEFAULT true,
    created_at       timestamptz   NOT NULL DEFAULT now(),
    updated_at       timestamptz   NOT NULL DEFAULT now(),
    version          bigint        NOT NULL DEFAULT 0,

    CONSTRAINT uq_services_tenant   UNIQUE (id, business_id),
    CONSTRAINT ck_services_name     CHECK (char_length(btrim(name)) BETWEEN 2 AND 120),
    CONSTRAINT ck_services_price    CHECK (price_cents BETWEEN 0 AND 10000000),
    CONSTRAINT ck_services_duration CHECK (duration_minutes BETWEEN 5 AND 600),
    CONSTRAINT ck_services_buffer   CHECK (buffer_minutes BETWEEN 0 AND 240)
);
CREATE UNIQUE INDEX uq_services_business_name ON services (business_id, lower(name));

-- N:N profissional ↔ serviço, garantidamente dentro do mesmo negócio.
CREATE TABLE professional_services (
    business_id     uuid NOT NULL,
    professional_id uuid NOT NULL,
    service_id      uuid NOT NULL,

    PRIMARY KEY (professional_id, service_id),
    CONSTRAINT fk_ps_professional FOREIGN KEY (professional_id, business_id)
        REFERENCES professionals (id, business_id) ON DELETE CASCADE,
    CONSTRAINT fk_ps_service FOREIGN KEY (service_id, business_id)
        REFERENCES services (id, business_id) ON DELETE CASCADE
);
CREATE INDEX ix_ps_service ON professional_services (service_id);

-- Expediente do profissional (hora local). Intervalos (ex.: almoço) são as
-- lacunas entre faixas: 09:00–12:00 e 13:00–18:00.
CREATE TABLE professional_working_hours (
    id              uuid     PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id     uuid     NOT NULL,
    professional_id uuid     NOT NULL,
    day_of_week     smallint NOT NULL,
    starts_at       time     NOT NULL,
    ends_at         time     NOT NULL,

    CONSTRAINT fk_pwh_professional FOREIGN KEY (professional_id, business_id)
        REFERENCES professionals (id, business_id) ON DELETE CASCADE,
    CONSTRAINT ck_pwh_dow   CHECK (day_of_week BETWEEN 1 AND 7),
    CONSTRAINT ck_pwh_range CHECK (ends_at > starts_at),
    CONSTRAINT ex_pwh_overlap EXCLUDE USING gist (
        professional_id WITH =,
        day_of_week WITH =,
        tsrange(DATE '2000-01-01' + starts_at, DATE '2000-01-01' + ends_at, '[)') WITH &&
    )
);
