ALTER TABLE member_notification ADD COLUMN dedupe_key TEXT;
CREATE UNIQUE INDEX uq_member_notification_dedupe
    ON member_notification(organization_id, dedupe_key) WHERE dedupe_key IS NOT NULL;

CREATE OR REPLACE FUNCTION member_notification_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.read_at IS NOT NULL OR NEW.id IS DISTINCT FROM OLD.id OR NEW.organization_id IS DISTINCT FROM OLD.organization_id
       OR NEW.member_id IS DISTINCT FROM OLD.member_id OR NEW.title IS DISTINCT FROM OLD.title
       OR NEW.message IS DISTINCT FROM OLD.message OR NEW.created_at IS DISTINCT FROM OLD.created_at
       OR NEW.dedupe_key IS DISTINCT FROM OLD.dedupe_key
       OR NEW.read_at IS NULL THEN RAISE EXCEPTION 'Notification immuable (seule sa lecture peut être enregistrée une fois)'; END IF;
    RETURN NEW;
END $$;
