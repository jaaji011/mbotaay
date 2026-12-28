CREATE TABLE loan_contract (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL REFERENCES organization(id),
    loan_type TEXT NOT NULL CHECK (loan_type IN ('MEMBER_LOAN','EXTERNAL_LOAN','EXTERNAL_GRANT')),
    fund_scope TEXT NOT NULL CHECK (fund_scope IN ('TONTINE','ORGANIZATION')),
    tontine_id UUID,
    member_id UUID,
    counterparty_name TEXT,
    principal_xof BIGINT NOT NULL CHECK (principal_xof > 0),
    purpose TEXT NOT NULL CHECK (length(btrim(purpose)) BETWEEN 2 AND 500),
    due_date DATE,
    status TEXT NOT NULL DEFAULT 'PENDING_VALIDATION'
        CHECK (status IN ('PENDING_VALIDATION','ACTIVE','REPAID','REVERSED','CANCELLED')),
    created_by UUID NOT NULL REFERENCES app_user(id),
    validated_by UUID REFERENCES app_user(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    validated_at TIMESTAMPTZ,
    UNIQUE (id, organization_id),
    FOREIGN KEY (tontine_id, organization_id) REFERENCES tontine(id, organization_id),
    FOREIGN KEY (member_id, organization_id) REFERENCES member(id, organization_id),
    CHECK ((fund_scope = 'TONTINE' AND tontine_id IS NOT NULL) OR (fund_scope = 'ORGANIZATION' AND tontine_id IS NULL)),
    CHECK ((loan_type = 'MEMBER_LOAN' AND member_id IS NOT NULL AND counterparty_name IS NULL)
        OR (loan_type IN ('EXTERNAL_LOAN','EXTERNAL_GRANT') AND member_id IS NULL AND counterparty_name IS NOT NULL
            AND length(btrim(counterparty_name)) BETWEEN 2 AND 160)),
    CHECK (status <> 'ACTIVE' OR (validated_by IS NOT NULL AND validated_at IS NOT NULL)),
    CHECK (validated_by IS NULL OR validated_by <> created_by)
);
CREATE INDEX idx_loan_org_status ON loan_contract(organization_id,status,created_at DESC);
CREATE INDEX idx_loan_member ON loan_contract(member_id);
ALTER TABLE loan_contract ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON loan_contract USING (organization_id=app_current_tenant()) WITH CHECK (organization_id=app_current_tenant());

CREATE TABLE loan_repayment (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL REFERENCES organization(id),
    loan_id UUID NOT NULL,
    amount_xof BIGINT NOT NULL CHECK (amount_xof > 0),
    status TEXT NOT NULL DEFAULT 'PENDING_VALIDATION'
        CHECK (status IN ('PENDING_VALIDATION','VALIDATED','REVERSED','CANCELLED')),
    created_by UUID NOT NULL REFERENCES app_user(id),
    validated_by UUID REFERENCES app_user(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    validated_at TIMESTAMPTZ,
    UNIQUE (id, organization_id),
    FOREIGN KEY (loan_id, organization_id) REFERENCES loan_contract(id, organization_id),
    CHECK (status <> 'VALIDATED' OR (validated_by IS NOT NULL AND validated_at IS NOT NULL)),
    CHECK (validated_by IS NULL OR validated_by <> created_by)
);
CREATE INDEX idx_loan_repayment_loan ON loan_repayment(loan_id,status);
ALTER TABLE loan_repayment ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON loan_repayment USING (organization_id=app_current_tenant()) WITH CHECK (organization_id=app_current_tenant());

CREATE FUNCTION loan_contract_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.organization_id IS DISTINCT FROM NEW.organization_id OR OLD.loan_type IS DISTINCT FROM NEW.loan_type
       OR OLD.fund_scope IS DISTINCT FROM NEW.fund_scope OR OLD.tontine_id IS DISTINCT FROM NEW.tontine_id
       OR OLD.member_id IS DISTINCT FROM NEW.member_id OR OLD.counterparty_name IS DISTINCT FROM NEW.counterparty_name
       OR OLD.principal_xof IS DISTINCT FROM NEW.principal_xof OR OLD.purpose IS DISTINCT FROM NEW.purpose
       OR OLD.due_date IS DISTINCT FROM NEW.due_date OR OLD.created_by IS DISTINCT FROM NEW.created_by
       OR OLD.created_at IS DISTINCT FROM NEW.created_at THEN RAISE EXCEPTION 'Les conditions initiales du prêt sont immuables'; END IF;
    IF OLD.status='PENDING_VALIDATION' AND NEW.status IN ('ACTIVE','CANCELLED') THEN
        IF NEW.status='ACTIVE' AND (NEW.validated_by IS NULL OR NEW.validated_at IS NULL OR NEW.validated_by=NEW.created_by) THEN
            RAISE EXCEPTION 'La validation du prêt doit être faite par une autre personne'; END IF;
        IF NEW.status='CANCELLED' AND (NEW.validated_by IS NOT NULL OR NEW.validated_at IS NOT NULL) THEN
            RAISE EXCEPTION 'Un prêt annulé ne peut pas être validé'; END IF;
    ELSIF (OLD.status='ACTIVE' AND NEW.status IN ('REPAID','REVERSED'))
       OR (OLD.status='REPAID' AND NEW.status='ACTIVE') THEN
        IF NEW.validated_by IS DISTINCT FROM OLD.validated_by OR NEW.validated_at IS DISTINCT FROM OLD.validated_at THEN
            RAISE EXCEPTION 'La validation du prêt ne peut pas être modifiée'; END IF;
    ELSE RAISE EXCEPTION 'Transition de prêt interdite : % → %',OLD.status,NEW.status; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER trg_loan_contract_guard BEFORE UPDATE ON loan_contract FOR EACH ROW EXECUTE FUNCTION loan_contract_guard();
CREATE TRIGGER trg_loan_contract_no_delete BEFORE DELETE ON loan_contract FOR EACH ROW EXECUTE FUNCTION forbid_mutation();

CREATE FUNCTION loan_repayment_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.organization_id IS DISTINCT FROM NEW.organization_id OR OLD.loan_id IS DISTINCT FROM NEW.loan_id
       OR OLD.amount_xof IS DISTINCT FROM NEW.amount_xof OR OLD.created_by IS DISTINCT FROM NEW.created_by
       OR OLD.created_at IS DISTINCT FROM NEW.created_at THEN RAISE EXCEPTION 'Les détails initiaux du remboursement sont immuables'; END IF;
    IF OLD.status='PENDING_VALIDATION' AND NEW.status IN ('VALIDATED','CANCELLED') THEN
        IF NEW.status='VALIDATED' AND (NEW.validated_by IS NULL OR NEW.validated_at IS NULL OR NEW.validated_by=NEW.created_by) THEN
            RAISE EXCEPTION 'La validation du remboursement doit être faite par une autre personne'; END IF;
        IF NEW.status='CANCELLED' AND (NEW.validated_by IS NOT NULL OR NEW.validated_at IS NOT NULL) THEN
            RAISE EXCEPTION 'Un remboursement refusé ne peut pas être validé'; END IF;
    ELSIF OLD.status='VALIDATED' AND NEW.status='REVERSED' THEN
        IF NEW.validated_by IS DISTINCT FROM OLD.validated_by OR NEW.validated_at IS DISTINCT FROM OLD.validated_at THEN
            RAISE EXCEPTION 'La validation du remboursement ne peut pas être modifiée'; END IF;
    ELSE RAISE EXCEPTION 'Transition de remboursement interdite : % → %',OLD.status,NEW.status; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER trg_loan_repayment_guard BEFORE UPDATE ON loan_repayment FOR EACH ROW EXECUTE FUNCTION loan_repayment_guard();
CREATE TRIGGER trg_loan_repayment_no_delete BEFORE DELETE ON loan_repayment FOR EACH ROW EXECUTE FUNCTION forbid_mutation();

ALTER TABLE ledger_entry ADD COLUMN loan_contract_id UUID;
ALTER TABLE ledger_entry ADD COLUMN loan_repayment_id UUID;
ALTER TABLE ledger_entry ADD CONSTRAINT fk_ledger_loan FOREIGN KEY (loan_contract_id,organization_id) REFERENCES loan_contract(id,organization_id);
ALTER TABLE ledger_entry ADD CONSTRAINT fk_ledger_loan_repayment FOREIGN KEY (loan_repayment_id,organization_id) REFERENCES loan_repayment(id,organization_id);
CREATE UNIQUE INDEX uq_ledger_loan_principal ON ledger_entry(loan_contract_id)
    WHERE loan_contract_id IS NOT NULL AND loan_repayment_id IS NULL AND entry_type IN ('LOAN','ADJUSTMENT');
CREATE UNIQUE INDEX uq_ledger_loan_repayment_type ON ledger_entry(loan_repayment_id,entry_type) WHERE loan_repayment_id IS NOT NULL;
CREATE INDEX idx_ledger_loan ON ledger_entry(loan_contract_id);

DO $$
DECLARE app_role text := coalesce(current_setting('app.db_role', true), 'mbotaay_app');
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname=app_role) THEN
        EXECUTE format('GRANT SELECT, INSERT, UPDATE ON loan_contract, loan_repayment TO %I',app_role);
        EXECUTE format('GRANT SELECT, INSERT ON ledger_entry TO %I',app_role);
    END IF;
END $$;
