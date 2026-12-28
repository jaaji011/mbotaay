-- Permissions personnalisables par association. Les lignes sont des dérogations explicites aux rôles Java.
CREATE TABLE role_permission (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL REFERENCES organization(id),
    role TEXT NOT NULL CHECK (role IN ('PRESIDENT','TREASURER','SECRETARY','COLLECTOR')),
    permission TEXT NOT NULL,
    enabled BOOLEAN NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (organization_id, role, permission),
    CHECK (permission IN (
        'MEMBER_READ','MEMBER_WRITE','TONTINE_READ','TONTINE_WRITE','PAYMENT_RECORD','PAYMENT_CONFIRM','PAYMENT_REVERSE',
        'PAYOUT_MANAGE','PAYOUT_VALIDATE','LEDGER_READ','DASHBOARD_READ','PENALTY_MANAGE','PENALTY_VALIDATE',
        'EXPENSE_MANAGE','EXPENSE_VALIDATE','LOAN_MANAGE','LOAN_VALIDATE'
    ))
);
ALTER TABLE role_permission ENABLE ROW LEVEL SECURITY;
CREATE POLICY role_permission_tenant ON role_permission
    USING (organization_id = app_current_tenant())
    WITH CHECK (organization_id = app_current_tenant());

-- Le filtre JWT ne s'exécute pas dans une transaction applicative : cette fonction étroite vérifie le couple
-- utilisateur/association/rôle et ne renvoie que ses dérogations de permissions.
CREATE FUNCTION auth_role_permissions(p_user UUID, p_organization UUID, p_role TEXT)
RETURNS TABLE(permission TEXT, enabled BOOLEAN)
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public, pg_temp AS $$
    SELECT rp.permission, rp.enabled
      FROM app_user u JOIN role_permission rp ON rp.organization_id = u.organization_id AND rp.role = u.role
     WHERE u.id = p_user AND u.organization_id = p_organization AND u.role = p_role
$$;
REVOKE ALL ON FUNCTION auth_role_permissions(UUID, UUID, TEXT) FROM PUBLIC;

DO $$
DECLARE app_role text := coalesce(current_setting('app.db_role', true), 'mbotaay_app');
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = app_role) THEN
        EXECUTE format('GRANT SELECT, INSERT, UPDATE ON role_permission TO %I', app_role);
        EXECUTE format('GRANT EXECUTE ON FUNCTION auth_role_permissions(uuid, uuid, text) TO %I', app_role);
    ELSE
        RAISE NOTICE 'Rôle % absent : droits non appliqués (à rejouer après sa création).', app_role;
    END IF;
END $$;
