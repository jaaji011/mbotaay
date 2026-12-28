ALTER TABLE subscription_invoice
    ADD CONSTRAINT uq_subscription_invoice_id_organization UNIQUE (id, organization_id);

CREATE TABLE subscription_wave_checkout (
    id                      UUID PRIMARY KEY,
    organization_id         UUID NOT NULL REFERENCES organization(id),
    invoice_id              UUID NOT NULL,
    wave_session_id         TEXT UNIQUE,
    launch_url              TEXT,
    amount_xof              BIGINT NOT NULL CHECK (amount_xof > 0),
    status                  TEXT NOT NULL DEFAULT 'REQUESTING'
                            CHECK (status IN ('REQUESTING','OPEN','PAID','FAILED','EXPIRED','DUPLICATE_PAYMENT')),
    transaction_id          TEXT UNIQUE,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at              TIMESTAMPTZ,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (id, organization_id),
    FOREIGN KEY (invoice_id, organization_id) REFERENCES subscription_invoice(id, organization_id),
    CHECK ((status = 'OPEN' AND wave_session_id IS NOT NULL AND launch_url IS NOT NULL AND expires_at IS NOT NULL)
        OR status <> 'OPEN')
);
CREATE UNIQUE INDEX uq_subscription_wave_checkout_active ON subscription_wave_checkout(invoice_id)
    WHERE status IN ('REQUESTING','OPEN');
CREATE INDEX idx_subscription_wave_checkout_org ON subscription_wave_checkout(organization_id, created_at DESC);
ALTER TABLE subscription_wave_checkout ENABLE ROW LEVEL SECURITY;
CREATE POLICY subscription_wave_checkout_isolation ON subscription_wave_checkout
    USING (organization_id = app_current_tenant() OR app_is_platform_admin())
    WITH CHECK (organization_id = app_current_tenant() OR app_is_platform_admin());

CREATE TABLE payment_webhook_event (
    provider       TEXT NOT NULL CHECK (provider IN ('WAVE')),
    event_id       TEXT NOT NULL,
    event_type     TEXT NOT NULL,
    outcome        TEXT NOT NULL DEFAULT 'RECEIVED'
                   CHECK (outcome IN ('RECEIVED','PROCESSED','IGNORED','REJECTED','DUPLICATE_PAYMENT')),
    received_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    processed_at   TIMESTAMPTZ,
    PRIMARY KEY (provider, event_id)
);
ALTER TABLE payment_webhook_event ENABLE ROW LEVEL SECURITY;
CREATE POLICY payment_webhook_event_platform_only ON payment_webhook_event
    USING (app_is_platform_admin()) WITH CHECK (app_is_platform_admin());

DO $$
DECLARE app_role text := coalesce(current_setting('app.db_role', true), 'mbotaay_app');
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = app_role) THEN
        EXECUTE format('GRANT SELECT, INSERT, UPDATE ON subscription_wave_checkout TO %I', app_role);
        EXECUTE format('REVOKE DELETE, TRUNCATE ON subscription_wave_checkout FROM %I', app_role);
        EXECUTE format('GRANT SELECT, INSERT, UPDATE ON payment_webhook_event TO %I', app_role);
        EXECUTE format('REVOKE DELETE, TRUNCATE ON payment_webhook_event FROM %I', app_role);
    ELSE
        RAISE NOTICE 'Rôle % absent : droits non appliqués (à rejouer après sa création).', app_role;
    END IF;
END $$;
