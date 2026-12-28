-- =====================================================================
-- V7 : gestion des utilisateurs
-- Mot de passe provisoire : l'utilisateur invité doit le changer à sa première connexion.
-- =====================================================================
ALTER TABLE app_user ADD COLUMN must_change_password BOOLEAN NOT NULL DEFAULT false;

-- La fonction de connexion renvoie désormais le drapeau (le type de retour change : on la recrée).
DROP FUNCTION auth_find_user(text);
CREATE FUNCTION auth_find_user(p_email text)
RETURNS TABLE (id uuid, organization_id uuid, password_hash text, role text, full_name text, status text,
               org_status text, must_change_password boolean)
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public, pg_temp AS $$
    SELECT u.id, u.organization_id, u.password_hash, u.role, u.full_name, u.status, o.status, u.must_change_password
    FROM app_user u LEFT JOIN organization o ON o.id = u.organization_id
    WHERE lower(u.email) = lower(p_email)
$$;
REVOKE ALL ON FUNCTION auth_find_user(text) FROM PUBLIC;

-- Le DROP a retiré le droit d'exécution du rôle applicatif : on le redonne (même logique que V3).
DO $$
DECLARE app_role text := coalesce(current_setting('app.db_role', true), 'mbotaay_app');
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = app_role) THEN
        EXECUTE format('GRANT EXECUTE ON FUNCTION auth_find_user(text) TO %I', app_role);
    ELSE
        RAISE NOTICE 'Rôle % absent : droit EXECUTE non appliqué (à rejouer après sa création).', app_role;
    END IF;
END $$;
