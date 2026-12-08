-- L'API de validation de session renvoie aussi les attributs utilisés par le filtre
-- pour limiter un compte sensible tant que la 2FA n'est pas activée.
DROP FUNCTION auth_session(uuid);
CREATE FUNCTION auth_session(p_user uuid)
RETURNS TABLE (token_version integer, status text, org_status text, role text, totp_enabled boolean)
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public, pg_temp AS $$
    SELECT u.token_version, u.status, o.status, u.role, u.totp_enabled
    FROM app_user u LEFT JOIN organization o ON o.id = u.organization_id
    WHERE u.id = p_user
$$;
REVOKE ALL ON FUNCTION auth_session(uuid) FROM PUBLIC;

DO $$
DECLARE app_role text := coalesce(current_setting('app.db_role', true), 'mbotaay_app');
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = app_role) THEN
        EXECUTE format('GRANT EXECUTE ON FUNCTION auth_session(uuid) TO %I', app_role);
    ELSE
        RAISE NOTICE 'Rôle % absent : droits non appliqués (à rejouer après sa création).', app_role;
    END IF;
END $$;
