ALTER TABLE app_user
    ADD COLUMN sex TEXT CHECK (sex IN ('F', 'M'));

-- Les comptes membres héritent du sexe déjà renseigné sur leur fiche.
UPDATE app_user u
   SET sex = m.sex
  FROM member m
 WHERE m.user_id = u.id
   AND u.sex IS NULL
   AND m.sex IS NOT NULL;

-- Expose uniquement le champ d’accord du genre à la fonction sécurisée de connexion.
DROP FUNCTION auth_find_user(text);
CREATE FUNCTION auth_find_user(p_email text)
RETURNS TABLE (id uuid, organization_id uuid, password_hash text, role text, full_name text, status text,
               org_status text, must_change_password boolean, token_version integer, totp_enabled boolean, sex text)
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public, pg_temp AS $$
    SELECT u.id, u.organization_id, u.password_hash, u.role, u.full_name, u.status, o.status,
           u.must_change_password, u.token_version, u.totp_enabled, u.sex
    FROM app_user u LEFT JOIN organization o ON o.id = u.organization_id
    WHERE lower(u.email) = lower(p_email)
$$;
REVOKE ALL ON FUNCTION auth_find_user(text) FROM PUBLIC;

DO $$
DECLARE app_role text := coalesce(current_setting('app.db_role', true), 'mbotaay_app');
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = app_role) THEN
        EXECUTE format('GRANT EXECUTE ON FUNCTION auth_find_user(text) TO %I', app_role);
    ELSE
        RAISE NOTICE 'Rôle % absent : droit EXECUTE non appliqué (à rejouer après sa création).', app_role;
    END IF;
END $$;
