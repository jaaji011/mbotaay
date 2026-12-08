-- Distingue les soldes espèces, bancaires et mobile money sans modifier les écritures historiques.
ALTER TABLE ledger_entry ADD COLUMN account_type TEXT NOT NULL DEFAULT 'CASH'
    CHECK (account_type IN ('CASH','BANK','MOBILE_MONEY'));
ALTER TABLE expense ADD COLUMN account_type TEXT NOT NULL DEFAULT 'CASH'
    CHECK (account_type IN ('CASH','BANK','MOBILE_MONEY'));
ALTER TABLE loan_contract ADD COLUMN account_type TEXT NOT NULL DEFAULT 'CASH'
    CHECK (account_type IN ('CASH','BANK','MOBILE_MONEY'));

UPDATE ledger_entry l SET account_type=CASE WHEN p.method='CASH' THEN 'CASH' ELSE 'MOBILE_MONEY' END
FROM payment p WHERE l.payment_id=p.id;
UPDATE ledger_entry l SET account_type=CASE WHEN p.method='CASH' THEN 'CASH' ELSE 'MOBILE_MONEY' END
FROM penalty_payment p WHERE l.penalty_payment_id=p.id;
UPDATE ledger_entry l SET account_type=e.account_type FROM expense e WHERE l.expense_id=e.id;
UPDATE ledger_entry l SET account_type=c.account_type FROM loan_contract c WHERE l.loan_contract_id=c.id;

CREATE INDEX idx_ledger_org_account_date ON ledger_entry(organization_id,account_type,created_at DESC);

CREATE FUNCTION lock_expense_account() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.account_type IS DISTINCT FROM NEW.account_type THEN RAISE EXCEPTION 'Le compte d''une dépense ne peut pas être modifié'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER trg_expense_account_immutable BEFORE UPDATE ON expense FOR EACH ROW EXECUTE FUNCTION lock_expense_account();

CREATE FUNCTION lock_loan_account() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.account_type IS DISTINCT FROM NEW.account_type THEN RAISE EXCEPTION 'Le compte d''un financement ne peut pas être modifié'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER trg_loan_account_immutable BEFORE UPDATE ON loan_contract FOR EACH ROW EXECUTE FUNCTION lock_loan_account();
