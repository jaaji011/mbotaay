-- Le téléphone devient l'identifiant de connexion ; l'e-mail reste une coordonnée facultative.
ALTER TABLE app_user ADD COLUMN phone TEXT;
ALTER TABLE app_user ALTER COLUMN email DROP NOT NULL;

-- Récupère le numéro des comptes déjà reliés à une fiche membre quand il peut être normalisé sans ambiguïté.
WITH member_phone AS (
    SELECT u.id,
           regexp_replace(m.phone, '[^0-9+]', '', 'g') AS raw
      FROM app_user u JOIN member m ON m.user_id = u.id
     WHERE u.phone IS NULL
)
UPDATE app_user u
   SET phone = CASE
       WHEN raw ~ '^[+][1-9][0-9]{7,14}$' THEN raw
       WHEN raw ~ '^00221[0-9]{9}$' THEN '+' || substring(raw FROM 3)
       WHEN raw ~ '^221[0-9]{9}$' THEN '+' || raw
       WHEN raw ~ '^[0-9]{9}$' THEN '+221' || raw
       ELSE NULL
   END
  FROM member_phone p
 WHERE u.id = p.id;

ALTER TABLE app_user ADD CONSTRAINT ck_app_user_phone_e164
    CHECK (phone IS NULL OR phone ~ '^[+][1-9][0-9]{7,14}$');
CREATE UNIQUE INDEX uq_app_user_phone ON app_user(phone) WHERE phone IS NOT NULL;

-- Invalide les sessions ouvertes avant le nouveau contrôle WhatsApp à la connexion.
UPDATE app_user SET token_version = token_version + 1;

DROP FUNCTION auth_find_user(text);
CREATE FUNCTION auth_find_user(p_email text)
RETURNS TABLE (id uuid, organization_id uuid, password_hash text, role text, full_name text, status text,
               org_status text, must_change_password boolean, token_version integer, totp_enabled boolean, sex text, phone text, email text)
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public, pg_temp AS $$
    SELECT u.id, u.organization_id, u.password_hash, u.role, u.full_name, u.status, o.status,
           u.must_change_password, u.token_version, u.totp_enabled, u.sex, u.phone, u.email
      FROM app_user u LEFT JOIN organization o ON o.id = u.organization_id
     WHERE lower(u.email) = lower(p_email)
$$;
REVOKE ALL ON FUNCTION auth_find_user(text) FROM PUBLIC;

CREATE FUNCTION auth_find_user_by_phone(p_phone text)
RETURNS TABLE (id uuid, organization_id uuid, password_hash text, role text, full_name text, status text,
               org_status text, must_change_password boolean, token_version integer, totp_enabled boolean, sex text, phone text, email text)
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public, pg_temp AS $$
    SELECT u.id, u.organization_id, u.password_hash, u.role, u.full_name, u.status, o.status,
           u.must_change_password, u.token_version, u.totp_enabled, u.sex, u.phone, u.email
      FROM app_user u LEFT JOIN organization o ON o.id = u.organization_id
     WHERE u.phone = p_phone
$$;
REVOKE ALL ON FUNCTION auth_find_user_by_phone(text) FROM PUBLIC;

DO $$
DECLARE app_role text := coalesce(current_setting('app.db_role', true), 'mbotaay_app');
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = app_role) THEN
        EXECUTE format('GRANT EXECUTE ON FUNCTION auth_find_user(text) TO %I', app_role);
        EXECUTE format('GRANT EXECUTE ON FUNCTION auth_find_user_by_phone(text) TO %I', app_role);
    ELSE
        RAISE NOTICE 'Rôle % absent : droits EXECUTE non appliqués (à rejouer après sa création).', app_role;
    END IF;
END $$;

-- Les blocages de connexion sont maintenant indexés par téléphone (clé ip|téléphone).
-- Ces fonctions doivent suivre ce nouveau format pour afficher et lever les blocages.
CREATE OR REPLACE FUNCTION rate_blocked_for_org(p_org uuid)
RETURNS TABLE (bucket text, key text, full_name text, email text, ip text, attempts integer, last_at timestamptz, retry_after integer)
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public, pg_temp AS $$
    SELECT g.bucket, g.key, u.full_name, coalesce(u.phone, u.email),
           CASE WHEN g.bucket = 'login_account' THEN split_part(g.key, '|', 1) END,
           g.attempts, g.last_at, rate_retry_after(g.bucket, g.key, g.max_events, g.window_s)
      FROM (SELECT e.bucket, e.key, e.max_events, e.window_s, count(*)::integer AS attempts, max(e.at) AS last_at
              FROM rate_event e
             WHERE e.bucket IN ('login_account', 'twofactor') AND e.at > now() - make_interval(secs => e.window_s)
             GROUP BY e.bucket, e.key, e.max_events, e.window_s
            HAVING count(*) >= e.max_events) g
      JOIN app_user u ON u.organization_id = p_org
       AND ((g.bucket = 'login_account' AND u.phone = substr(g.key, strpos(g.key, '|') + 1))
         OR (g.bucket = 'twofactor' AND u.id::text = g.key))
     ORDER BY g.last_at DESC
$$;

CREATE OR REPLACE FUNCTION rate_unblock_for_org(p_org uuid, p_bucket text, p_key text)
RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_temp AS $$
DECLARE n integer;
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM app_user u WHERE u.organization_id = p_org
          AND ((p_bucket = 'login_account' AND u.phone = substr(p_key, strpos(p_key, '|') + 1))
            OR (p_bucket = 'twofactor' AND u.id::text = p_key))) THEN
        RETURN 0;
    END IF;
    DELETE FROM rate_event WHERE bucket = p_bucket AND key = p_key;
    GET DIAGNOSTICS n = ROW_COUNT;
    RETURN n;
END $$;

CREATE OR REPLACE FUNCTION rate_blocked_all()
RETURNS TABLE (bucket text, key text, org_name text, full_name text, email text, ip text,
               attempts integer, last_at timestamptz, retry_after integer)
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public, pg_temp AS $$
    SELECT g.bucket, g.key, o.name, u.full_name, coalesce(u.phone, u.email),
           CASE WHEN g.bucket = 'login_account' THEN split_part(g.key, '|', 1)
                WHEN g.bucket IN ('login_ip', 'twofactor_ip', 'forgot', 'reset', 'register', 'whatsapp_send_ip') THEN g.key END,
           g.attempts, g.last_at, rate_retry_after(g.bucket, g.key, g.max_events, g.window_s)
      FROM (SELECT e.bucket, e.key, e.max_events, e.window_s, count(*)::integer AS attempts, max(e.at) AS last_at
              FROM rate_event e
             WHERE left(e.bucket, 6) <> 'alert_' AND e.at > now() - make_interval(secs => e.window_s)
             GROUP BY e.bucket, e.key, e.max_events, e.window_s
            HAVING count(*) >= e.max_events) g
      LEFT JOIN app_user u ON (g.bucket = 'login_account' AND u.phone = substr(g.key, strpos(g.key, '|') + 1))
                          OR (g.bucket IN ('twofactor', 'whatsapp_send') AND u.id::text = g.key)
      LEFT JOIN organization o ON o.id = u.organization_id
    UNION ALL
    SELECT 'account_lock', l.user_id::text, o.name, u.full_name, coalesce(u.phone, u.email), NULL::text,
           l.strike_count, l.locked_at, -1
      FROM security_account_lock l JOIN app_user u ON u.id = l.user_id
      LEFT JOIN organization o ON o.id = u.organization_id
     WHERE l.unlocked_at IS NULL
     ORDER BY last_at DESC
$$;

DO $$
DECLARE app_role text := coalesce(current_setting('app.db_role', true), 'mbotaay_app');
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = app_role) THEN
        EXECUTE format('GRANT EXECUTE ON FUNCTION rate_blocked_for_org(uuid) TO %I', app_role);
        EXECUTE format('GRANT EXECUTE ON FUNCTION rate_unblock_for_org(uuid, text, text) TO %I', app_role);
        EXECUTE format('GRANT EXECUTE ON FUNCTION rate_blocked_all() TO %I', app_role);
    END IF;
END $$;
