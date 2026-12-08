-- Un compte ayant subi trois blocages temporaires distincts en 30 jours est verrouillé jusqu'à une levée plateforme.
CREATE TABLE security_account_strike (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id     UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    bucket      TEXT NOT NULL CHECK (bucket IN ('LOGIN','TWO_FACTOR')),
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_security_account_strike_user ON security_account_strike(user_id, recorded_at DESC);

CREATE TABLE security_account_lock (
    user_id       UUID PRIMARY KEY REFERENCES app_user(id) ON DELETE CASCADE,
    locked_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    reason        TEXT NOT NULL CHECK (reason IN ('LOGIN','TWO_FACTOR')),
    strike_count  INTEGER NOT NULL CHECK (strike_count >= 3),
    unlocked_at   TIMESTAMPTZ,
    unlocked_by   UUID REFERENCES app_user(id)
);
CREATE INDEX idx_security_account_lock_active ON security_account_lock(locked_at DESC) WHERE unlocked_at IS NULL;

CREATE FUNCTION security_account_locked(p_user uuid)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public, pg_temp AS $$
    SELECT EXISTS (SELECT 1 FROM security_account_lock WHERE user_id = p_user AND unlocked_at IS NULL)
$$;

CREATE FUNCTION security_record_account_strike(p_user uuid, p_bucket text)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_temp AS $$
DECLARE n integer;
BEGIN
    IF p_bucket NOT IN ('LOGIN','TWO_FACTOR') OR NOT EXISTS (SELECT 1 FROM app_user WHERE id = p_user) THEN
        RETURN false;
    END IF;
    PERFORM pg_advisory_xact_lock(hashtextextended('security-lock|' || p_user::text, 0));
    INSERT INTO security_account_strike(user_id, bucket) VALUES (p_user, p_bucket);
    DELETE FROM security_account_strike WHERE user_id = p_user AND recorded_at < now() - interval '30 days';
    SELECT count(*)::integer INTO n FROM security_account_strike
     WHERE user_id = p_user AND recorded_at >= now() - interval '30 days';
    IF n >= 3 THEN
        INSERT INTO security_account_lock(user_id, reason, strike_count)
        VALUES (p_user, p_bucket, n)
        ON CONFLICT (user_id) DO UPDATE
          SET locked_at = now(), reason = EXCLUDED.reason, strike_count = EXCLUDED.strike_count,
              unlocked_at = NULL, unlocked_by = NULL
          WHERE security_account_lock.unlocked_at IS NOT NULL;
    END IF;
    RETURN EXISTS (SELECT 1 FROM security_account_lock WHERE user_id = p_user AND unlocked_at IS NULL);
END $$;

CREATE FUNCTION security_clear_account_strikes(p_user uuid, p_bucket text)
RETURNS void LANGUAGE sql SECURITY DEFINER SET search_path = public, pg_temp AS $$
    DELETE FROM security_account_strike WHERE user_id = p_user AND bucket = p_bucket
$$;

CREATE FUNCTION security_unlock_account(p_user uuid, p_actor uuid)
RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_temp AS $$
DECLARE n integer;
BEGIN
    UPDATE security_account_lock SET unlocked_at = now(), unlocked_by = p_actor
     WHERE user_id = p_user AND unlocked_at IS NULL;
    GET DIAGNOSTICS n = ROW_COUNT;
    IF n > 0 THEN
        DELETE FROM security_account_strike WHERE user_id = p_user;
    END IF;
    RETURN n;
END $$;

CREATE OR REPLACE FUNCTION rate_blocked_all()
RETURNS TABLE (bucket text, key text, org_name text, full_name text, email text, ip text,
               attempts integer, last_at timestamptz, retry_after integer)
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public, pg_temp AS $$
    SELECT g.bucket, g.key, o.name, u.full_name, u.email,
           CASE WHEN g.bucket = 'login_account' THEN split_part(g.key, '|', 1)
                WHEN g.bucket IN ('login_ip', 'twofactor_ip', 'forgot', 'reset', 'register') THEN g.key END,
           g.attempts, g.last_at, rate_retry_after(g.bucket, g.key, g.max_events, g.window_s)
    FROM (SELECT e.bucket, e.key, e.max_events, e.window_s, count(*)::integer AS attempts, max(e.at) AS last_at
          FROM rate_event e
          WHERE left(e.bucket, 6) <> 'alert_' AND e.at > now() - make_interval(secs => e.window_s)
          GROUP BY e.bucket, e.key, e.max_events, e.window_s
          HAVING count(*) >= e.max_events) g
    LEFT JOIN app_user u ON (g.bucket = 'login_account' AND lower(u.email) = lower(substr(g.key, strpos(g.key, '|') + 1)))
                         OR (g.bucket = 'twofactor' AND u.id::text = g.key)
    LEFT JOIN organization o ON o.id = u.organization_id
    UNION ALL
    SELECT 'account_lock', l.user_id::text, o.name, u.full_name, u.email, NULL::text,
           l.strike_count, l.locked_at, -1
      FROM security_account_lock l JOIN app_user u ON u.id = l.user_id
      LEFT JOIN organization o ON o.id = u.organization_id
     WHERE l.unlocked_at IS NULL
    ORDER BY last_at DESC
$$;

REVOKE ALL ON FUNCTION security_account_locked(uuid) FROM PUBLIC;
REVOKE ALL ON FUNCTION security_record_account_strike(uuid, text) FROM PUBLIC;
REVOKE ALL ON FUNCTION security_clear_account_strikes(uuid, text) FROM PUBLIC;
REVOKE ALL ON FUNCTION security_unlock_account(uuid, uuid) FROM PUBLIC;
REVOKE ALL ON FUNCTION rate_blocked_all() FROM PUBLIC;

DO $$
DECLARE app_role text := coalesce(current_setting('app.db_role', true), 'mbotaay_app');
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = app_role) THEN
        EXECUTE format('GRANT EXECUTE ON FUNCTION security_account_locked(uuid) TO %I', app_role);
        EXECUTE format('GRANT EXECUTE ON FUNCTION security_record_account_strike(uuid, text) TO %I', app_role);
        EXECUTE format('GRANT EXECUTE ON FUNCTION security_clear_account_strikes(uuid, text) TO %I', app_role);
        EXECUTE format('GRANT EXECUTE ON FUNCTION security_unlock_account(uuid, uuid) TO %I', app_role);
        EXECUTE format('GRANT EXECUTE ON FUNCTION rate_blocked_all() TO %I', app_role);
        EXECUTE format('REVOKE ALL ON security_account_strike, security_account_lock FROM %I', app_role);
    ELSE
        RAISE NOTICE 'Rôle % absent : droits non appliqués (à rejouer après sa création).', app_role;
    END IF;
END $$;
