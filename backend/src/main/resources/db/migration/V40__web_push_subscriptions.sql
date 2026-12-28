ALTER TABLE notification_outbox DROP CONSTRAINT notification_outbox_channel_type_check;
ALTER TABLE notification_outbox
    ADD CONSTRAINT notification_outbox_channel_type_check CHECK (channel_type IN ('SMS','WHATSAPP','PUSH'));

CREATE TABLE web_push_subscription (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL REFERENCES organization(id),
    member_id UUID NOT NULL,
    endpoint TEXT NOT NULL CHECK (length(endpoint) BETWEEN 1 AND 2048),
    p256dh TEXT NOT NULL CHECK (length(p256dh) BETWEEN 40 AND 128),
    auth_secret TEXT NOT NULL CHECK (length(auth_secret) BETWEEN 16 AND 64),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (id, organization_id),
    UNIQUE (organization_id, endpoint),
    FOREIGN KEY (member_id, organization_id) REFERENCES member(id, organization_id)
);
CREATE INDEX idx_web_push_subscription_member ON web_push_subscription(organization_id, member_id);
ALTER TABLE web_push_subscription ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON web_push_subscription
    USING (organization_id=app_current_tenant()) WITH CHECK (organization_id=app_current_tenant());

DO $$
DECLARE app_role text := coalesce(current_setting('app.db_role', true), 'mbotaay_app');
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname=app_role) THEN
        EXECUTE format('GRANT SELECT, INSERT, DELETE ON web_push_subscription TO %I', app_role);
    END IF;
END $$;
