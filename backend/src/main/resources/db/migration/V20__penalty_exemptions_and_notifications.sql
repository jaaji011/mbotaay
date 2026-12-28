CREATE TABLE penalty_exemption (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL REFERENCES organization(id),
    penalty_id UUID NOT NULL,
    amount_xof BIGINT NOT NULL CHECK (amount_xof > 0),
    reason TEXT NOT NULL CHECK (length(btrim(reason)) >= 5),
    requested_by UUID NOT NULL REFERENCES app_user(id),
    requested_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    status TEXT NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','APPROVED','REJECTED')),
    decided_by UUID REFERENCES app_user(id),
    decided_at TIMESTAMPTZ,
    rejection_note TEXT,
    UNIQUE (id, organization_id),
    FOREIGN KEY (penalty_id, organization_id) REFERENCES penalty(id, organization_id),
    CHECK ((status = 'PENDING' AND decided_by IS NULL AND decided_at IS NULL)
        OR (status IN ('APPROVED','REJECTED') AND decided_by IS NOT NULL AND decided_at IS NOT NULL)),
    CHECK (decided_by IS NULL OR decided_by <> requested_by),
    CHECK (status <> 'REJECTED' OR (rejection_note IS NOT NULL AND length(btrim(rejection_note)) >= 5))
);
CREATE UNIQUE INDEX uq_penalty_exemption_pending ON penalty_exemption(penalty_id) WHERE status='PENDING';
CREATE INDEX idx_penalty_exemption_penalty ON penalty_exemption(penalty_id,requested_at DESC);
ALTER TABLE penalty_exemption ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON penalty_exemption
    USING (organization_id=app_current_tenant()) WITH CHECK (organization_id=app_current_tenant());

CREATE FUNCTION penalty_exemption_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.status <> 'PENDING' THEN RAISE EXCEPTION 'Une décision d''exonération est définitive'; END IF;
    IF NEW.penalty_id IS DISTINCT FROM OLD.penalty_id OR NEW.amount_xof IS DISTINCT FROM OLD.amount_xof
       OR NEW.reason IS DISTINCT FROM OLD.reason OR NEW.requested_by IS DISTINCT FROM OLD.requested_by
       OR NEW.requested_at IS DISTINCT FROM OLD.requested_at THEN
        RAISE EXCEPTION 'La demande d''exonération est immuable';
    END IF;
    IF NEW.status NOT IN ('APPROVED','REJECTED') THEN RAISE EXCEPTION 'Transition d''exonération invalide'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER trg_penalty_exemption_guard BEFORE UPDATE ON penalty_exemption FOR EACH ROW EXECUTE FUNCTION penalty_exemption_guard();

CREATE TABLE member_notification (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL REFERENCES organization(id),
    member_id UUID NOT NULL,
    title TEXT NOT NULL CHECK (length(title) BETWEEN 1 AND 160),
    message TEXT NOT NULL CHECK (length(message) BETWEEN 1 AND 1000),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    read_at TIMESTAMPTZ,
    FOREIGN KEY (member_id, organization_id) REFERENCES member(id, organization_id)
);
CREATE INDEX idx_member_notification_unread ON member_notification(member_id,created_at DESC) WHERE read_at IS NULL;
ALTER TABLE member_notification ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON member_notification
    USING (organization_id=app_current_tenant()) WITH CHECK (organization_id=app_current_tenant());

CREATE FUNCTION member_notification_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.read_at IS NOT NULL OR NEW.id IS DISTINCT FROM OLD.id OR NEW.organization_id IS DISTINCT FROM OLD.organization_id
       OR NEW.member_id IS DISTINCT FROM OLD.member_id OR NEW.title IS DISTINCT FROM OLD.title
       OR NEW.message IS DISTINCT FROM OLD.message OR NEW.created_at IS DISTINCT FROM OLD.created_at
       OR NEW.read_at IS NULL THEN RAISE EXCEPTION 'Notification immuable (seule sa lecture peut être enregistrée une fois)'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER trg_member_notification_guard BEFORE UPDATE ON member_notification FOR EACH ROW EXECUTE FUNCTION member_notification_guard();

DO $$
DECLARE app_role text := coalesce(current_setting('app.db_role', true), 'mbotaay_app');
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname=app_role) THEN
        EXECUTE format('GRANT SELECT, INSERT, UPDATE ON penalty_exemption TO %I',app_role);
        EXECUTE format('GRANT SELECT, INSERT, UPDATE ON member_notification TO %I',app_role);
    END IF;
END $$;
