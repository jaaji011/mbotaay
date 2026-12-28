-- Le catalogue est lisible par les parcours d'inscription et de facturation.
-- Les requêtes d'écriture du backend ne passent la policy que dans le contexte
-- plateforme établi par le filtre après validation du JWT.
ALTER TABLE subscription_plan ENABLE ROW LEVEL SECURITY;

CREATE POLICY subscription_plan_read
    ON subscription_plan
    FOR SELECT
    USING (true);

CREATE POLICY subscription_plan_platform_update
    ON subscription_plan
    FOR UPDATE
    USING (app_is_platform_admin())
    WITH CHECK (app_is_platform_admin());

DO $$
DECLARE app_role text := coalesce(current_setting('app.db_role', true), 'mbotaay_app');
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = app_role) THEN
        EXECUTE format('REVOKE INSERT, DELETE, TRUNCATE ON subscription_plan FROM %I', app_role);
        EXECUTE format('GRANT SELECT, UPDATE ON subscription_plan TO %I', app_role);
    ELSE
        RAISE NOTICE 'Rôle % absent : droits du catalogue non ajustés (à rejouer après sa création).', app_role;
    END IF;
END $$;

