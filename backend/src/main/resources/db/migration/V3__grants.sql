-- =====================================================================
-- V3 : droits du rôle applicatif (principe du moindre privilège)
-- Le rôle est créé par db/init/01-create-app-role.sh (ou par l'infra).
-- Le bloc est conditionnel pour ne pas échouer si le rôle n'existe pas encore.
-- =====================================================================
DO $$
DECLARE app_role text := coalesce(current_setting('app.db_role', true), 'mbotaay_app');
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = app_role) THEN
        RAISE NOTICE 'Rôle % absent : droits non appliqués (à rejouer après sa création).', app_role;
        RETURN;
    END IF;

    EXECUTE format('GRANT USAGE ON SCHEMA public TO %I', app_role);
    EXECUTE format('GRANT SELECT, INSERT, UPDATE ON ALL TABLES IN SCHEMA public TO %I', app_role);
    EXECUTE format('GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO %I', app_role);
    EXECUTE format('GRANT EXECUTE ON FUNCTION auth_find_user(text) TO %I', app_role);

    -- Grand livre et audit : écriture seule (pas d'UPDATE, pas de DELETE)
    EXECUTE format('REVOKE UPDATE, DELETE, TRUNCATE ON ledger_entry FROM %I', app_role);
    EXECUTE format('REVOKE UPDATE, DELETE, TRUNCATE ON audit_log FROM %I', app_role);
    -- Aucune suppression physique de données financières
    EXECUTE format('REVOKE DELETE ON payment, payout, installment FROM %I', app_role);
END $$;
