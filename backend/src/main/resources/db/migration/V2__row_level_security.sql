-- =====================================================================
-- V2 : isolation multi-tenant par Row Level Security (RLS)
-- L'application positionne 'app.current_tenant' à chaque transaction
-- (set_config(..., true) => valeur locale à la transaction).
-- Sans tenant défini, AUCUNE ligne n'est visible (échec sûr).
-- NB : la RLS ne s'applique pas au propriétaire des tables ; l'application
-- doit se connecter avec un rôle distinct (mbotaay_app).
-- =====================================================================

CREATE FUNCTION app_current_tenant() RETURNS uuid
LANGUAGE sql STABLE AS $$
    SELECT nullif(current_setting('app.current_tenant', true), '')::uuid
$$;

CREATE FUNCTION app_is_platform_admin() RETURNS boolean
LANGUAGE sql STABLE AS $$
    SELECT coalesce(nullif(current_setting('app.platform_admin', true), '')::boolean, false)
$$;

-- Tables de données d'association : strictement limitées au tenant courant.
-- Même le propriétaire de la plateforme n'y accède pas.
DO $$
DECLARE t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['app_user','member','tontine','tontine_participant','installment',
                             'payment','payout','ledger_entry','audit_log']
    LOOP
        EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
        EXECUTE format(
          'CREATE POLICY tenant_isolation ON %I
             USING (organization_id = app_current_tenant())
             WITH CHECK (organization_id = app_current_tenant())', t);
    END LOOP;
END $$;

-- Organisation et abonnement : visibles du tenant concerné, et du propriétaire de la plateforme.
ALTER TABLE organization ENABLE ROW LEVEL SECURITY;
CREATE POLICY org_isolation ON organization
    USING (id = app_current_tenant() OR app_is_platform_admin())
    WITH CHECK (id = app_current_tenant() OR app_is_platform_admin());

ALTER TABLE subscription ENABLE ROW LEVEL SECURITY;
CREATE POLICY subscription_isolation ON subscription
    USING (organization_id = app_current_tenant() OR app_is_platform_admin())
    WITH CHECK (organization_id = app_current_tenant() OR app_is_platform_admin());

-- Le propriétaire de la plateforme (sans organisation) peut être créé/lu avec le drapeau plateforme.
CREATE POLICY platform_users ON app_user
    USING (organization_id IS NULL AND app_is_platform_admin())
    WITH CHECK (organization_id IS NULL AND app_is_platform_admin());

-- Connexion : l'organisation n'est pas encore connue. Fonction étroite, SECURITY DEFINER
-- (exécutée avec les droits du propriétaire, donc hors RLS), qui ne renvoie que le nécessaire.
CREATE FUNCTION auth_find_user(p_email text)
RETURNS TABLE (id uuid, organization_id uuid, password_hash text, role text, full_name text, status text, org_status text)
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public, pg_temp AS $$
    SELECT u.id, u.organization_id, u.password_hash, u.role, u.full_name, u.status, o.status
    FROM app_user u LEFT JOIN organization o ON o.id = u.organization_id
    WHERE lower(u.email) = lower(p_email)
$$;
REVOKE ALL ON FUNCTION auth_find_user(text) FROM PUBLIC;
