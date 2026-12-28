CREATE TABLE registration_email_code (
    email           TEXT PRIMARY KEY,
    code_hash       TEXT NOT NULL,
    expires_at      TIMESTAMPTZ NOT NULL,
    sent_at         TIMESTAMPTZ NOT NULL,
    attempt_count   SMALLINT NOT NULL DEFAULT 0 CHECK (attempt_count BETWEEN 0 AND 5)
);

REVOKE ALL ON registration_email_code FROM PUBLIC;

CREATE FUNCTION auth_issue_registration_code(p_email text, p_code_hash text)
RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_temp AS $$
DECLARE previous_sent_at timestamptz;
BEGIN
    PERFORM pg_advisory_xact_lock(hashtextextended('registration-code|' || lower(p_email), 0));
    SELECT sent_at INTO previous_sent_at FROM registration_email_code WHERE email = lower(p_email) FOR UPDATE;
    IF FOUND AND previous_sent_at > now() - interval '60 seconds' THEN
        RETURN false;
    END IF;
    INSERT INTO registration_email_code(email, code_hash, expires_at, sent_at, attempt_count)
    VALUES (lower(p_email), p_code_hash, now() + interval '5 minutes', now(), 0)
    ON CONFLICT (email) DO UPDATE SET code_hash = EXCLUDED.code_hash,
        expires_at = EXCLUDED.expires_at, sent_at = EXCLUDED.sent_at, attempt_count = 0;
    RETURN true;
END $$;
REVOKE ALL ON FUNCTION auth_issue_registration_code(text, text) FROM PUBLIC;

CREATE FUNCTION auth_consume_registration_code(p_email text, p_code_hash text)
RETURNS text
LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_temp AS $$
DECLARE entry registration_email_code%ROWTYPE;
BEGIN
    SELECT * INTO entry FROM registration_email_code WHERE email = lower(p_email) FOR UPDATE;
    IF NOT FOUND OR entry.expires_at <= now() THEN
        DELETE FROM registration_email_code WHERE email = lower(p_email);
        RETURN 'EXPIRED';
    END IF;
    IF entry.attempt_count >= 5 THEN
        RETURN 'LOCKED';
    END IF;
    IF entry.code_hash <> p_code_hash THEN
        UPDATE registration_email_code SET attempt_count = attempt_count + 1 WHERE email = lower(p_email);
        RETURN 'INVALID';
    END IF;
    DELETE FROM registration_email_code WHERE email = lower(p_email);
    RETURN 'VALID';
END $$;
REVOKE ALL ON FUNCTION auth_consume_registration_code(text, text) FROM PUBLIC;

DO $$
DECLARE app_role text := coalesce(current_setting('app.db_role', true), 'mbotaay_app');
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = app_role) THEN
        EXECUTE format('GRANT EXECUTE ON FUNCTION auth_issue_registration_code(text, text) TO %I', app_role);
        EXECUTE format('GRANT EXECUTE ON FUNCTION auth_consume_registration_code(text, text) TO %I', app_role);
        EXECUTE format('REVOKE ALL ON registration_email_code FROM %I', app_role);
    END IF;
END $$;
