-- Encaissements traçables des pénalités, avec rapprochement mobile et contrepassation.
CREATE TABLE penalty_payment (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL REFERENCES organization(id),
    penalty_id UUID NOT NULL,
    amount_xof BIGINT NOT NULL CHECK (amount_xof > 0),
    method TEXT NOT NULL CHECK (method IN ('CASH','WAVE','ORANGE_MONEY','FREE_MONEY')),
    status TEXT NOT NULL CHECK (status IN ('PENDING_VERIFICATION','CONFIRMED','REVERSED','FAILED')),
    provider_ref TEXT,
    receipt_number TEXT UNIQUE,
    recorded_by UUID NOT NULL REFERENCES app_user(id),
    paid_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    confirmed_by UUID REFERENCES app_user(id),
    confirmed_at TIMESTAMPTZ,
    UNIQUE (id, organization_id),
    FOREIGN KEY (penalty_id, organization_id) REFERENCES penalty(id, organization_id),
    CHECK ((status <> 'CONFIRMED') OR (confirmed_by IS NOT NULL AND confirmed_at IS NOT NULL AND receipt_number IS NOT NULL))
);
CREATE INDEX idx_penalty_payment_penalty ON penalty_payment(penalty_id, paid_at);
ALTER TABLE penalty_payment ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON penalty_payment
    USING (organization_id = app_current_tenant())
    WITH CHECK (organization_id = app_current_tenant());

ALTER TABLE ledger_entry ADD COLUMN penalty_payment_id UUID;
ALTER TABLE ledger_entry ADD CONSTRAINT fk_ledger_penalty_payment
    FOREIGN KEY (penalty_payment_id, organization_id) REFERENCES penalty_payment(id, organization_id);
CREATE UNIQUE INDEX uq_ledger_penalty_payment_type ON ledger_entry(penalty_payment_id, entry_type)
    WHERE penalty_payment_id IS NOT NULL;
CREATE INDEX idx_ledger_penalty_payment ON ledger_entry(penalty_payment_id);

DO $$
DECLARE app_role text := coalesce(current_setting('app.db_role', true), 'mbotaay_app');
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = app_role) THEN
        EXECUTE format('GRANT SELECT, INSERT, UPDATE ON penalty_payment TO %I', app_role);
        EXECUTE format('GRANT SELECT, INSERT ON ledger_entry TO %I', app_role);
    END IF;
END $$;
