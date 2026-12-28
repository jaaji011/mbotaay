-- Factures d'abonnement : le prix et le forfait sont figés au moment de l'émission.
CREATE TABLE subscription_invoice (
    id                   UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id      UUID NOT NULL REFERENCES organization(id),
    source_subscription_id UUID REFERENCES subscription(id),
    plan_id              UUID NOT NULL REFERENCES subscription_plan(id),
    invoice_number       TEXT NOT NULL UNIQUE,
    plan_code            TEXT NOT NULL,
    plan_name            TEXT NOT NULL,
    billing_period       TEXT NOT NULL CHECK (billing_period IN ('WEEKLY','MONTHLY','QUARTERLY','YEARLY')),
    amount_xof           BIGINT NOT NULL CHECK (amount_xof >= 0),
    status               TEXT NOT NULL DEFAULT 'DUE' CHECK (status IN ('DUE','PAID','VOID')),
    due_at               TIMESTAMPTZ NOT NULL,
    period_starts_at     TIMESTAMPTZ NOT NULL,
    period_ends_at       TIMESTAMPTZ NOT NULL,
    payment_reference    TEXT,
    issued_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    paid_at              TIMESTAMPTZ,
    issued_by            UUID REFERENCES app_user(id),
    recorded_by          UUID REFERENCES app_user(id),
    CHECK (period_ends_at > period_starts_at),
    CHECK ((status = 'PAID') = (paid_at IS NOT NULL))
);
CREATE UNIQUE INDEX uq_subscription_invoice_source ON subscription_invoice(source_subscription_id)
    WHERE source_subscription_id IS NOT NULL;
CREATE UNIQUE INDEX uq_subscription_invoice_due_org ON subscription_invoice(organization_id) WHERE status = 'DUE';
CREATE UNIQUE INDEX uq_subscription_invoice_payment_ref ON subscription_invoice(lower(payment_reference))
    WHERE payment_reference IS NOT NULL;
CREATE INDEX idx_subscription_invoice_org ON subscription_invoice(organization_id, issued_at DESC);

ALTER TABLE subscription_invoice ENABLE ROW LEVEL SECURITY;
CREATE POLICY subscription_invoice_isolation ON subscription_invoice
    USING (organization_id = app_current_tenant() OR app_is_platform_admin())
    WITH CHECK (organization_id = app_current_tenant() OR app_is_platform_admin());

-- Utilisée par le filtre HTTP avant le démarrage d'une transaction applicative.
CREATE FUNCTION auth_subscription_active(p_org uuid)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public, pg_temp AS $$
    SELECT EXISTS (
        SELECT 1 FROM subscription s
         WHERE s.organization_id = p_org AND s.status IN ('TRIAL','ACTIVE')
           AND s.starts_at <= now() AND s.ends_at > now()
    )
$$;
REVOKE ALL ON FUNCTION auth_subscription_active(uuid) FROM PUBLIC;

DO $$
DECLARE app_role text := coalesce(current_setting('app.db_role', true), 'mbotaay_app');
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = app_role) THEN
        EXECUTE format('GRANT SELECT, INSERT, UPDATE ON subscription_invoice TO %I', app_role);
        EXECUTE format('REVOKE DELETE, TRUNCATE ON subscription_invoice FROM %I', app_role);
        EXECUTE format('GRANT EXECUTE ON FUNCTION auth_subscription_active(uuid) TO %I', app_role);
    ELSE
        RAISE NOTICE 'Rôle % absent : droits non appliqués (à rejouer après sa création).', app_role;
    END IF;
END $$;
