CREATE TABLE notification_outbox (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL REFERENCES organization(id),
    member_id UUID NOT NULL,
    channel_type TEXT NOT NULL CHECK (channel_type IN ('SMS','WHATSAPP')),
    title TEXT NOT NULL CHECK (length(title) BETWEEN 1 AND 160),
    message TEXT NOT NULL CHECK (length(message) BETWEEN 1 AND 1000),
    dedupe_key TEXT NOT NULL CHECK (length(dedupe_key) BETWEEN 1 AND 160),
    status TEXT NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','SENT','FAILED','CANCELLED')),
    attempt_count INTEGER NOT NULL DEFAULT 0 CHECK (attempt_count >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    sent_at TIMESTAMPTZ,
    last_error TEXT CHECK (last_error IS NULL OR length(last_error) <= 500),
    UNIQUE (id, organization_id),
    FOREIGN KEY (member_id, organization_id) REFERENCES member(id, organization_id),
    UNIQUE (organization_id, channel_type, dedupe_key),
    CHECK ((status='SENT' AND sent_at IS NOT NULL) OR (status<>'SENT' AND sent_at IS NULL))
);
CREATE INDEX idx_notification_outbox_pending ON notification_outbox(next_attempt_at,created_at) WHERE status='PENDING';
ALTER TABLE notification_outbox ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON notification_outbox
    USING (organization_id=app_current_tenant()) WITH CHECK (organization_id=app_current_tenant());

CREATE FUNCTION notification_outbox_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.status <> 'PENDING' THEN RAISE EXCEPTION 'Livraison externe déjà terminée'; END IF;
    IF NEW.id IS DISTINCT FROM OLD.id OR NEW.organization_id IS DISTINCT FROM OLD.organization_id
       OR NEW.member_id IS DISTINCT FROM OLD.member_id OR NEW.channel_type IS DISTINCT FROM OLD.channel_type
       OR NEW.title IS DISTINCT FROM OLD.title OR NEW.message IS DISTINCT FROM OLD.message
       OR NEW.dedupe_key IS DISTINCT FROM OLD.dedupe_key OR NEW.created_at IS DISTINCT FROM OLD.created_at THEN
        RAISE EXCEPTION 'Contenu de notification immuable';
    END IF;
    IF NEW.status NOT IN ('PENDING','SENT','FAILED','CANCELLED') OR NEW.attempt_count < OLD.attempt_count THEN
        RAISE EXCEPTION 'Transition de livraison invalide';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER trg_notification_outbox_guard BEFORE UPDATE ON notification_outbox FOR EACH ROW EXECUTE FUNCTION notification_outbox_guard();

DO $$
DECLARE app_role text := coalesce(current_setting('app.db_role', true), 'mbotaay_app');
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname=app_role) THEN
        EXECUTE format('GRANT SELECT, INSERT, UPDATE ON notification_outbox TO %I',app_role);
    END IF;
END $$;
