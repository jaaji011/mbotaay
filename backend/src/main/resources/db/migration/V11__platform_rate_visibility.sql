-- =====================================================================
-- V11 : vue du propriétaire de la plateforme sur TOUS les blocages (y compris par adresse IP seule)
-- =====================================================================
-- Les compteurs « alert_* » servent seulement à n'envoyer qu'une alerte par e-mail et par heure : ils ne sont pas des blocages.
CREATE FUNCTION rate_blocked_all()
RETURNS TABLE (bucket text, key text, org_name text, full_name text, email text, ip text, attempts integer, last_at timestamptz, retry_after integer)
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public, pg_temp AS $$
    SELECT g.bucket, g.key, o.name, u.full_name, u.email,
           CASE WHEN g.bucket = 'login_account' THEN split_part(g.key, '|', 1)
                WHEN g.bucket IN ('login_ip', 'twofactor_ip', 'forgot', 'reset', 'register') THEN g.key END,
           g.attempts, g.last_at, rate_retry_after(g.bucket, g.key, g.max_events, g.window_s)
    FROM (SELECT e.bucket, e.key, e.max_events, e.window_s, count(*)::integer AS attempts, max(e.at) AS last_at
          FROM rate_event e
          WHERE e.bucket NOT LIKE 'alert\_%' AND e.at > now() - make_interval(secs => e.window_s)
          GROUP BY e.bucket, e.key, e.max_events, e.window_s
          HAVING count(*) >= e.max_events) g
    LEFT JOIN app_user u ON (g.bucket = 'login_account' AND lower(u.email) = lower(substr(g.key, strpos(g.key, '|') + 1)))
                         OR (g.bucket = 'twofactor' AND u.id::text = g.key)
    LEFT JOIN organization o ON o.id = u.organization_id
    ORDER BY g.last_at DESC
$$;

-- Lève un blocage quel qu'il soit (propriétaire de la plateforme uniquement : l'appelant vérifie le rôle).
CREATE FUNCTION rate_unblock_any(p_bucket text, p_key text)
RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_temp AS $$
DECLARE n integer;
BEGIN
    IF p_bucket LIKE 'alert\_%' THEN
        RETURN 0;
    END IF;
    DELETE FROM rate_event WHERE bucket = p_bucket AND key = p_key;
    GET DIAGNOSTICS n = ROW_COUNT;
    RETURN n;
END $$;

REVOKE ALL ON FUNCTION rate_blocked_all() FROM PUBLIC;
REVOKE ALL ON FUNCTION rate_unblock_any(text, text) FROM PUBLIC;

DO $$
DECLARE app_role text := coalesce(current_setting('app.db_role', true), 'mbotaay_app');
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = app_role) THEN
        EXECUTE format('GRANT EXECUTE ON FUNCTION rate_blocked_all() TO %I', app_role);
        EXECUTE format('GRANT EXECUTE ON FUNCTION rate_unblock_any(text, text) TO %I', app_role);
    ELSE
        RAISE NOTICE 'Rôle % absent : droits non appliqués (à rejouer après sa création).', app_role;
    END IF;
END $$;
