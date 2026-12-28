-- Dépenses proposées, approuvées à quatre yeux puis inscrites au grand livre.
CREATE TABLE expense (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL REFERENCES organization(id),
    fund_scope TEXT NOT NULL CHECK (fund_scope IN ('TONTINE','ORGANIZATION')),
    tontine_id UUID,
    category TEXT NOT NULL CHECK (length(btrim(category)) BETWEEN 2 AND 80),
    description TEXT NOT NULL CHECK (length(btrim(description)) BETWEEN 2 AND 500),
    amount_xof BIGINT NOT NULL CHECK (amount_xof > 0),
    status TEXT NOT NULL DEFAULT 'PENDING_VALIDATION'
        CHECK (status IN ('PENDING_VALIDATION','VALIDATED','REVERSED','CANCELLED')),
    created_by UUID NOT NULL REFERENCES app_user(id),
    validated_by UUID REFERENCES app_user(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    validated_at TIMESTAMPTZ,
    UNIQUE (id, organization_id),
    FOREIGN KEY (tontine_id, organization_id) REFERENCES tontine(id, organization_id),
    CHECK ((fund_scope = 'TONTINE' AND tontine_id IS NOT NULL)
        OR (fund_scope = 'ORGANIZATION' AND tontine_id IS NULL)),
    CHECK (status <> 'VALIDATED' OR (validated_by IS NOT NULL AND validated_at IS NOT NULL)),
    CHECK (validated_by IS NULL OR validated_by <> created_by)
);
CREATE INDEX idx_expense_org_status_created ON expense(organization_id, status, created_at DESC);
ALTER TABLE expense ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON expense USING (organization_id = app_current_tenant())
    WITH CHECK (organization_id = app_current_tenant());

CREATE FUNCTION expense_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.organization_id IS DISTINCT FROM NEW.organization_id OR OLD.fund_scope IS DISTINCT FROM NEW.fund_scope
       OR OLD.tontine_id IS DISTINCT FROM NEW.tontine_id OR OLD.category IS DISTINCT FROM NEW.category
       OR OLD.description IS DISTINCT FROM NEW.description OR OLD.amount_xof IS DISTINCT FROM NEW.amount_xof
       OR OLD.created_by IS DISTINCT FROM NEW.created_by OR OLD.created_at IS DISTINCT FROM NEW.created_at THEN
        RAISE EXCEPTION 'Les détails initiaux d''une dépense sont immuables';
    END IF;
    IF OLD.status = 'PENDING_VALIDATION' AND NEW.status = 'VALIDATED' THEN
        IF NEW.validated_by IS NULL OR NEW.validated_at IS NULL OR NEW.validated_by = NEW.created_by THEN
            RAISE EXCEPTION 'La validation doit être tracée et faite par une autre personne';
        END IF;
    ELSIF OLD.status = 'PENDING_VALIDATION' AND NEW.status = 'CANCELLED' THEN
        IF NEW.validated_by IS NOT NULL OR NEW.validated_at IS NOT NULL THEN
            RAISE EXCEPTION 'Une dépense refusée ne peut pas porter de validation';
        END IF;
    ELSIF OLD.status = 'VALIDATED' AND NEW.status = 'REVERSED' THEN
        IF NEW.validated_by IS DISTINCT FROM OLD.validated_by OR NEW.validated_at IS DISTINCT FROM OLD.validated_at THEN
            RAISE EXCEPTION 'La trace de validation ne peut pas être modifiée';
        END IF;
    ELSE
        RAISE EXCEPTION 'Transition de dépense interdite : % → %', OLD.status, NEW.status;
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER trg_expense_guard BEFORE UPDATE ON expense FOR EACH ROW EXECUTE FUNCTION expense_guard();
CREATE TRIGGER trg_expense_no_delete BEFORE DELETE ON expense FOR EACH ROW EXECUTE FUNCTION forbid_mutation();

ALTER TABLE ledger_entry ADD COLUMN expense_id UUID;
ALTER TABLE ledger_entry ADD CONSTRAINT fk_ledger_expense
    FOREIGN KEY (expense_id, organization_id) REFERENCES expense(id, organization_id);
CREATE UNIQUE INDEX uq_ledger_expense_type ON ledger_entry(expense_id, entry_type) WHERE expense_id IS NOT NULL;
CREATE INDEX idx_ledger_expense ON ledger_entry(expense_id);

DO $$
DECLARE app_role text := coalesce(current_setting('app.db_role', true), 'mbotaay_app');
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = app_role) THEN
        EXECUTE format('GRANT SELECT, INSERT, UPDATE ON expense TO %I', app_role);
        EXECUTE format('GRANT SELECT, INSERT ON ledger_entry TO %I', app_role);
    END IF;
END $$;
