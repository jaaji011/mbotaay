-- L'application utilise désormais un code e-mail à usage unique pour les administrateurs.
-- Supprime les anciens secrets TOTP chiffrés et empreintes de secours, qui ne sont plus utilisés.
DROP FUNCTION IF EXISTS auth_find_user(text);
DROP FUNCTION IF EXISTS auth_find_user_by_phone(text);
DROP FUNCTION IF EXISTS auth_session(uuid);

ALTER TABLE app_user DROP CONSTRAINT IF EXISTS chk_totp_secret;
ALTER TABLE app_user
    DROP COLUMN IF EXISTS totp_secret_enc,
    DROP COLUMN IF EXISTS totp_enabled,
    DROP COLUMN IF EXISTS totp_last_step,
    DROP COLUMN IF EXISTS recovery_code_hashes;

CREATE FUNCTION auth_find_user(p_email text)
RETURNS TABLE (id uuid, organization_id uuid, password_hash text, role text, full_name text, status text,
               org_status text, must_change_password boolean, token_version integer, sex text, phone text, email text)
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public, pg_temp AS $$
    SELECT u.id, u.organization_id, u.password_hash, u.role, u.full_name, u.status, o.status,
           u.must_change_password, u.token_version, u.sex, u.phone, u.email
      FROM app_user u LEFT JOIN organization o ON o.id = u.organization_id
     WHERE lower(u.email) = lower(p_email)
$$;
REVOKE ALL ON FUNCTION auth_find_user(text) FROM PUBLIC;

CREATE FUNCTION auth_find_user_by_phone(p_phone text)
RETURNS TABLE (id uuid, organization_id uuid, password_hash text, role text, full_name text, status text,
               org_status text, must_change_password boolean, token_version integer, sex text, phone text, email text)
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public, pg_temp AS $$
    SELECT u.id, u.organization_id, u.password_hash, u.role, u.full_name, u.status, o.status,
           u.must_change_password, u.token_version, u.sex, u.phone, u.email
      FROM app_user u LEFT JOIN organization o ON o.id = u.organization_id
     WHERE u.phone = p_phone
$$;
REVOKE ALL ON FUNCTION auth_find_user_by_phone(text) FROM PUBLIC;

CREATE FUNCTION auth_session(p_user uuid)
RETURNS TABLE (token_version integer, status text, org_status text)
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public, pg_temp AS $$
    SELECT u.token_version, u.status, o.status
      FROM app_user u LEFT JOIN organization o ON o.id = u.organization_id
     WHERE u.id = p_user
$$;
REVOKE ALL ON FUNCTION auth_session(uuid) FROM PUBLIC;

DO $$
DECLARE app_role text := coalesce(current_setting('app.db_role', true), 'mbotaay_app');
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = app_role) THEN
        EXECUTE format('GRANT EXECUTE ON FUNCTION auth_find_user(text) TO %I', app_role);
        EXECUTE format('GRANT EXECUTE ON FUNCTION auth_find_user_by_phone(text) TO %I', app_role);
        EXECUTE format('GRANT EXECUTE ON FUNCTION auth_session(uuid) TO %I', app_role);
    ELSE
        RAISE NOTICE 'Rôle % absent : droits des fonctions non appliqués (à rejouer après sa création).', app_role;
    END IF;
END $$;
