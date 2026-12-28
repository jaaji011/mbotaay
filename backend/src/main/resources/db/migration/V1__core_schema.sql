-- =====================================================================
-- V1 : schéma cœur (multi-tenant par colonne organization_id)
-- Montants : BIGINT en FCFA (XOF n'a pas de centimes).
-- =====================================================================
CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- ---------- Plateforme (tables globales, non rattachées à un tenant) ----------
CREATE TABLE subscription_plan (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    code            TEXT NOT NULL UNIQUE,
    name            TEXT NOT NULL,
    billing_period  TEXT NOT NULL CHECK (billing_period IN ('TRIAL','WEEKLY','MONTHLY','QUARTERLY','YEARLY')),
    price_xof       BIGINT NOT NULL CHECK (price_xof >= 0),
    max_members     INTEGER,            -- NULL = illimité
    max_tontines    INTEGER,
    features        JSONB NOT NULL DEFAULT '{}'::jsonb,
    active          BOOLEAN NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- ---------- Organisations (tenants) ----------
CREATE TABLE organization (
    id                UUID PRIMARY KEY,                 -- généré côté application
    name              TEXT NOT NULL,
    slug              TEXT NOT NULL UNIQUE,
    status            TEXT NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','SUSPENDED')),
    country           TEXT NOT NULL DEFAULT 'SN',
    currency          TEXT NOT NULL DEFAULT 'XOF',
    language          TEXT NOT NULL DEFAULT 'fr' CHECK (language IN ('fr','wo')),
    logo_url          TEXT,
    address           TEXT,
    phone             TEXT,
    president_name    TEXT,
    treasurer_name    TEXT,
    primary_color     TEXT NOT NULL DEFAULT '#0f766e',
    bank_details      TEXT,
    bylaws            TEXT,
    fiscal_year_start DATE,
    settings          JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE subscription (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id  UUID NOT NULL REFERENCES organization(id),
    plan_id          UUID NOT NULL REFERENCES subscription_plan(id),
    status           TEXT NOT NULL CHECK (status IN ('TRIAL','ACTIVE','EXPIRED','SUSPENDED','CANCELLED')),
    starts_at        TIMESTAMPTZ NOT NULL,
    ends_at          TIMESTAMPTZ NOT NULL,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_subscription_org ON subscription(organization_id);

-- ---------- Utilisateurs ----------
-- organization_id NULL = propriétaire de la plateforme (PLATFORM_ADMIN)
CREATE TABLE app_user (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id  UUID REFERENCES organization(id),
    email            TEXT NOT NULL,
    password_hash    TEXT NOT NULL,
    full_name        TEXT NOT NULL,
    role             TEXT NOT NULL CHECK (role IN
                       ('PLATFORM_ADMIN','ORG_ADMIN','PRESIDENT','TREASURER','SECRETARY','COLLECTOR','MEMBER')),
    status           TEXT NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','DISABLED')),
    last_login_at    TIMESTAMPTZ,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK ((role = 'PLATFORM_ADMIN') = (organization_id IS NULL))
);
CREATE UNIQUE INDEX uq_app_user_email ON app_user (lower(email));

-- ---------- Membres ----------
CREATE TABLE member (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id  UUID NOT NULL REFERENCES organization(id),
    member_number    TEXT NOT NULL,
    first_name       TEXT NOT NULL,
    last_name        TEXT NOT NULL,
    sex              TEXT CHECK (sex IN ('F','M')),
    phone            TEXT NOT NULL,
    address          TEXT,
    profession       TEXT,
    category         TEXT,
    photo_url        TEXT,
    joined_on        DATE NOT NULL DEFAULT CURRENT_DATE,
    status           TEXT NOT NULL DEFAULT 'ACTIVE'
                       CHECK (status IN ('ACTIVE','SUSPENDED','RESIGNED','EXCLUDED','ARCHIVED')),
    notes            TEXT,
    user_id          UUID REFERENCES app_user(id),
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (organization_id, member_number),
    UNIQUE (id, organization_id)
);
CREATE INDEX idx_member_org_status ON member(organization_id, status);

-- ---------- Tontines ----------
CREATE TABLE tontine (
    id                       UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id          UUID NOT NULL REFERENCES organization(id),
    name                     TEXT NOT NULL,
    description              TEXT,
    type                     TEXT NOT NULL CHECK (type IN
                               ('ROTATIVE','DAILY','WEEKLY','MONTHLY','SAVINGS','FIXED','VARIABLE','SPECIAL','MIXED')),
    frequency                TEXT NOT NULL CHECK (frequency IN ('DAILY','WEEKLY','MONTHLY','YEARLY','FREE')),
    contribution_amount_xof  BIGINT CHECK (contribution_amount_xof IS NULL OR contribution_amount_xof > 0),
    start_date               DATE NOT NULL,
    end_date                 DATE,
    status                   TEXT NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','ACTIVE','SUSPENDED','CLOSED')),
    rotation_mode            TEXT NOT NULL DEFAULT 'MANUAL' CHECK (rotation_mode IN ('MANUAL','AUTO')),
    penalty_rule             JSONB,
    rules                    TEXT,
    created_at               TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (id, organization_id),
    CHECK (end_date IS NULL OR end_date >= start_date)
);
CREATE INDEX idx_tontine_org ON tontine(organization_id, status);

CREATE TABLE tontine_participant (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id  UUID NOT NULL REFERENCES organization(id),
    tontine_id       UUID NOT NULL,
    member_id        UUID NOT NULL,
    rotation_order   INTEGER CHECK (rotation_order IS NULL OR rotation_order > 0),
    status           TEXT NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','LEFT')),
    joined_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (tontine_id, member_id),
    UNIQUE (tontine_id, rotation_order),
    -- empêche de lier une tontine et un membre d'organisations différentes
    FOREIGN KEY (tontine_id, organization_id) REFERENCES tontine(id, organization_id),
    FOREIGN KEY (member_id, organization_id)  REFERENCES member(id, organization_id)
);

-- ---------- Échéances ----------
CREATE TABLE installment (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id   UUID NOT NULL REFERENCES organization(id),
    tontine_id        UUID NOT NULL,
    member_id         UUID NOT NULL,
    cycle_no          INTEGER NOT NULL CHECK (cycle_no > 0),
    due_date          DATE NOT NULL,
    amount_due_xof    BIGINT NOT NULL CHECK (amount_due_xof > 0),
    amount_paid_xof   BIGINT NOT NULL DEFAULT 0 CHECK (amount_paid_xof >= 0),
    status            TEXT NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','PARTIAL','PAID','CANCELLED')),
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (tontine_id, member_id, cycle_no),
    UNIQUE (id, organization_id),
    CHECK (amount_paid_xof <= amount_due_xof),
    FOREIGN KEY (tontine_id, organization_id) REFERENCES tontine(id, organization_id),
    FOREIGN KEY (member_id, organization_id)  REFERENCES member(id, organization_id)
);
CREATE INDEX idx_installment_due ON installment(organization_id, status, due_date);

-- ---------- Paiements ----------
CREATE SEQUENCE receipt_seq;

CREATE TABLE payment (
    id                   UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id      UUID NOT NULL REFERENCES organization(id),
    tontine_id           UUID NOT NULL,
    member_id            UUID NOT NULL,
    installment_id       UUID NOT NULL,
    amount_xof           BIGINT NOT NULL CHECK (amount_xof > 0),
    method               TEXT NOT NULL CHECK (method IN ('CASH','WAVE','ORANGE_MONEY','FREE_MONEY')),
    confirmation_source  TEXT NOT NULL CHECK (confirmation_source IN ('MANUAL','OPERATOR_WEBHOOK','RECONCILIATION')),
    status               TEXT NOT NULL CHECK (status IN ('PENDING_VERIFICATION','CONFIRMED','REVERSED','FAILED')),
    provider_ref         TEXT,
    receipt_number       TEXT UNIQUE,
    note                 TEXT,
    paid_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    recorded_by          UUID NOT NULL REFERENCES app_user(id),
    created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (id, organization_id),
    -- RÈGLE MÉTIER : un paiement mobile saisi à la main ne peut pas être « confirmé »
    CONSTRAINT chk_mobile_needs_operator CHECK (
        NOT (method <> 'CASH' AND confirmation_source = 'MANUAL' AND status IN ('CONFIRMED','REVERSED'))
    ),
    FOREIGN KEY (tontine_id, organization_id)     REFERENCES tontine(id, organization_id),
    FOREIGN KEY (member_id, organization_id)      REFERENCES member(id, organization_id),
    FOREIGN KEY (installment_id, organization_id) REFERENCES installment(id, organization_id)
);
CREATE UNIQUE INDEX uq_payment_provider_ref ON payment(organization_id, method, provider_ref)
    WHERE provider_ref IS NOT NULL;
CREATE INDEX idx_payment_installment ON payment(installment_id);

-- ---------- Distributions aux bénéficiaires ----------
CREATE TABLE payout (
    id                     UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id        UUID NOT NULL REFERENCES organization(id),
    tontine_id             UUID NOT NULL,
    cycle_no               INTEGER NOT NULL CHECK (cycle_no > 0),
    beneficiary_member_id  UUID NOT NULL,
    expected_xof           BIGINT NOT NULL CHECK (expected_xof >= 0),
    distributed_xof        BIGINT CHECK (distributed_xof IS NULL OR distributed_xof >= 0),
    status                 TEXT NOT NULL DEFAULT 'PLANNED'
                             CHECK (status IN ('PLANNED','PENDING_VALIDATION','VALIDATED','PAID','CANCELLED')),
    created_by             UUID NOT NULL REFERENCES app_user(id),
    validated_by           UUID REFERENCES app_user(id),
    distributed_at         TIMESTAMPTZ,
    created_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (tontine_id, cycle_no),
    UNIQUE (id, organization_id),
    -- Contrôle « quatre yeux » : celui qui crée une distribution ne peut pas la valider
    CHECK (validated_by IS NULL OR validated_by <> created_by),
    FOREIGN KEY (tontine_id, organization_id)            REFERENCES tontine(id, organization_id),
    FOREIGN KEY (beneficiary_member_id, organization_id) REFERENCES member(id, organization_id)
);

-- ---------- Grand livre (immuable) ----------
CREATE TABLE ledger_entry (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id  UUID NOT NULL REFERENCES organization(id),
    tontine_id       UUID,
    fund_scope       TEXT NOT NULL DEFAULT 'TONTINE' CHECK (fund_scope IN ('TONTINE','ORGANIZATION')),
    entry_type       TEXT NOT NULL CHECK (entry_type IN
                       ('CONTRIBUTION','PENALTY','PAYOUT','EXPENSE','LOAN','REFUND','ADJUSTMENT','REVERSAL')),
    direction        TEXT NOT NULL CHECK (direction IN ('IN','OUT')),
    amount_xof       BIGINT NOT NULL CHECK (amount_xof > 0),
    payment_id       UUID,
    payout_id        UUID,
    member_id        UUID,
    reversal_of      UUID UNIQUE REFERENCES ledger_entry(id),   -- une écriture ne peut être contrepassée qu'une fois
    reference        TEXT NOT NULL,
    description      TEXT,
    created_by       UUID NOT NULL REFERENCES app_user(id),
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    -- Cloisonnement des fonds : une écriture appartient à UNE tontine, ou aux frais généraux
    CHECK ((fund_scope = 'TONTINE' AND tontine_id IS NOT NULL)
        OR (fund_scope = 'ORGANIZATION' AND tontine_id IS NULL)),
    FOREIGN KEY (tontine_id, organization_id) REFERENCES tontine(id, organization_id),
    FOREIGN KEY (payment_id, organization_id) REFERENCES payment(id, organization_id),
    FOREIGN KEY (payout_id, organization_id)  REFERENCES payout(id, organization_id)
);
CREATE INDEX idx_ledger_org_tontine ON ledger_entry(organization_id, tontine_id, created_at);
CREATE INDEX idx_ledger_payment ON ledger_entry(payment_id);

-- Interdit toute modification ou suppression (défense en profondeur, en plus des droits SQL)
CREATE FUNCTION forbid_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '% est en écriture seule : utilisez une contrepassation (opération %)', TG_TABLE_NAME, TG_OP;
END $$;

CREATE TRIGGER trg_ledger_immutable
    BEFORE UPDATE OR DELETE ON ledger_entry
    FOR EACH ROW EXECUTE FUNCTION forbid_mutation();

-- ---------- Journal d'audit (append-only) ----------
CREATE TABLE audit_log (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id  UUID,
    user_id          UUID,
    action           TEXT NOT NULL,
    entity_type      TEXT NOT NULL,
    entity_id        UUID,
    details          JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_audit_org_time ON audit_log(organization_id, created_at DESC);

CREATE TRIGGER trg_audit_immutable
    BEFORE UPDATE OR DELETE ON audit_log
    FOR EACH ROW EXECUTE FUNCTION forbid_mutation();

-- ---------- Soldes par fonds (jamais de mélange entre tontines) ----------
CREATE VIEW v_fund_balance WITH (security_invoker = true) AS
SELECT organization_id,
       tontine_id,
       fund_scope,
       SUM(CASE direction WHEN 'IN' THEN amount_xof ELSE -amount_xof END) AS balance_xof
FROM ledger_entry
GROUP BY organization_id, tontine_id, fund_scope;
