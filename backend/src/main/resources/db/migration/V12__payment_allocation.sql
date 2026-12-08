-- =====================================================================
-- V12 : avances — un paiement supérieur au reste dû est REPORTÉ sur les échéances suivantes du même membre
-- =====================================================================
-- Un paiement reste UN seul encaissement (un reçu, une écriture de grand livre du montant total) ; cette table dit
-- comment il a été réparti entre les échéances. Elle sert aussi à tout défaire à l'identique lors d'une contrepassation.
-- Append-only : le rôle applicatif ne peut ni modifier ni supprimer une répartition.
CREATE TABLE payment_allocation (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id  UUID NOT NULL REFERENCES organization(id),
    payment_id       UUID NOT NULL,
    installment_id   UUID NOT NULL,
    amount_xof       BIGINT NOT NULL CHECK (amount_xof > 0),
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (payment_id, installment_id),
    FOREIGN KEY (payment_id, organization_id)     REFERENCES payment(id, organization_id),
    FOREIGN KEY (installment_id, organization_id) REFERENCES installment(id, organization_id)
);
CREATE INDEX idx_payment_allocation_installment ON payment_allocation(installment_id);

ALTER TABLE payment_allocation ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON payment_allocation
    USING (organization_id = app_current_tenant())
    WITH CHECK (organization_id = app_current_tenant());

DO $$
DECLARE app_role text := coalesce(current_setting('app.db_role', true), 'mbotaay_app');
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = app_role) THEN
        EXECUTE format('GRANT SELECT, INSERT ON payment_allocation TO %I', app_role);
    ELSE
        RAISE NOTICE 'Rôle % absent : droits non appliqués (à rejouer après sa création).', app_role;
    END IF;
END $$;
