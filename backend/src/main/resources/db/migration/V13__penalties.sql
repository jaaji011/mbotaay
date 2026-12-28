-- =====================================================================
-- V13 : pénalités de retard calculées automatiquement, avec validation et exonération motivée
-- =====================================================================
-- Une pénalité par échéance (UNIQUE). Cycle de vie :
--   PROPOSED  (calculée par la tâche planifiée ; son montant est rafraîchi chaque jour tant qu'elle n'est pas décidée)
--   APPLIED   (validée par un responsable : le montant est FIGÉ)
--   EXEMPTION_REQUESTED -> EXEMPTED  (exonération motivée, décidée par une AUTRE personne que le demandeur)
-- Une exonération refusée remet la pénalité à PROPOSED. Aucune pénalité n'est supprimée.
CREATE TABLE penalty (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id         UUID NOT NULL REFERENCES organization(id),
    tontine_id              UUID NOT NULL,
    member_id               UUID NOT NULL,
    installment_id          UUID NOT NULL,
    amount_xof              BIGINT NOT NULL CHECK (amount_xof > 0),
    late_days               INTEGER NOT NULL CHECK (late_days > 0),
    calculated_on           DATE NOT NULL,
    rule_snapshot           JSONB NOT NULL,                 -- la règle de la tontine au moment du calcul (traçabilité)
    status                  TEXT NOT NULL DEFAULT 'PROPOSED'
                              CHECK (status IN ('PROPOSED','APPLIED','EXEMPTION_REQUESTED','EXEMPTED')),
    validated_by            UUID REFERENCES app_user(id),
    validated_at            TIMESTAMPTZ,
    exemption_reason        TEXT,
    exemption_requested_by  UUID REFERENCES app_user(id),
    exemption_requested_at  TIMESTAMPTZ,
    exemption_decided_by    UUID REFERENCES app_user(id),
    exemption_decided_at    TIMESTAMPTZ,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (installment_id),
    UNIQUE (id, organization_id),
    FOREIGN KEY (tontine_id, organization_id)     REFERENCES tontine(id, organization_id),
    FOREIGN KEY (member_id, organization_id)      REFERENCES member(id, organization_id),
    FOREIGN KEY (installment_id, organization_id) REFERENCES installment(id, organization_id),
    CONSTRAINT chk_penalty_applied   CHECK (status <> 'APPLIED' OR (validated_by IS NOT NULL AND validated_at IS NOT NULL)),
    CONSTRAINT chk_penalty_exemption_requested
        CHECK (status NOT IN ('EXEMPTION_REQUESTED','EXEMPTED')
               OR (exemption_reason IS NOT NULL AND length(btrim(exemption_reason)) >= 5 AND exemption_requested_by IS NOT NULL)),
    CONSTRAINT chk_penalty_exempted  CHECK (status <> 'EXEMPTED' OR exemption_decided_by IS NOT NULL),
    -- Contrôle « quatre yeux » : on ne décide pas de sa propre demande d'exonération
    CONSTRAINT chk_penalty_four_eyes CHECK (exemption_decided_by IS NULL OR exemption_decided_by <> exemption_requested_by)
);
CREATE INDEX idx_penalty_org_status ON penalty(organization_id, status);
CREATE INDEX idx_penalty_member ON penalty(member_id);

ALTER TABLE penalty ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON penalty
    USING (organization_id = app_current_tenant())
    WITH CHECK (organization_id = app_current_tenant());

-- États définitifs : une pénalité appliquée ou exonérée ne change plus (ni montant, ni état).
-- Le montant et la date de calcul ne bougent que tant qu'elle est PROPOSED.
CREATE FUNCTION penalty_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.status IN ('APPLIED', 'EXEMPTED') THEN
        RAISE EXCEPTION 'Une pénalité % ne peut plus être modifiée', lower(OLD.status);
    END IF;
    IF OLD.status = 'EXEMPTION_REQUESTED' AND NEW.amount_xof IS DISTINCT FROM OLD.amount_xof THEN
        RAISE EXCEPTION 'Le montant est figé pendant une demande d''exonération';
    END IF;
    IF NEW.tontine_id IS DISTINCT FROM OLD.tontine_id OR NEW.member_id IS DISTINCT FROM OLD.member_id
       OR NEW.installment_id IS DISTINCT FROM OLD.installment_id THEN
        RAISE EXCEPTION 'La tontine, le membre et l''échéance d''une pénalité ne sont pas modifiables';
    END IF;
    NEW.updated_at := now();
    RETURN NEW;
END $$;
CREATE TRIGGER trg_penalty_guard BEFORE UPDATE ON penalty FOR EACH ROW EXECUTE FUNCTION penalty_guard();

DO $$
DECLARE app_role text := coalesce(current_setting('app.db_role', true), 'mbotaay_app');
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = app_role) THEN
        EXECUTE format('GRANT SELECT, INSERT, UPDATE ON penalty TO %I', app_role);   -- pas de DELETE : jamais supprimée
    ELSE
        RAISE NOTICE 'Rôle % absent : droits non appliqués (à rejouer après sa création).', app_role;
    END IF;
END $$;
