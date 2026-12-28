-- Une correction conserve l'affectation originale et indique sa destination effective.
CREATE TABLE payment_allocation_correction (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid NOT NULL REFERENCES organization(id),
    allocation_id uuid NOT NULL UNIQUE REFERENCES payment_allocation(id),
    destination_id uuid NOT NULL,
    reason text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY (destination_id, organization_id) REFERENCES installment(id, organization_id)
);
ALTER TABLE payment_allocation_correction ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON payment_allocation_correction
    USING (organization_id = app_current_tenant()) WITH CHECK (organization_id = app_current_tenant());
CREATE VIEW effective_payment_allocation WITH (security_invoker = true) AS
SELECT a.id, a.organization_id, a.payment_id, coalesce(c.destination_id, a.installment_id) AS installment_id,
       a.amount_xof, a.created_at
FROM payment_allocation a LEFT JOIN payment_allocation_correction c ON c.allocation_id = a.id;
DO $$
DECLARE app_role text := coalesce(current_setting('app.db_role', true), 'mbotaay_app');
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = app_role) THEN
        EXECUTE format('GRANT SELECT ON payment_allocation_correction, effective_payment_allocation TO %I', app_role);
    END IF;
END $$;
