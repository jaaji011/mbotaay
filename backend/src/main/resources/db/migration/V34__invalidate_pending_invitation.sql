-- L'administrateur peut corriger une invitation en attente. Les anciens liens
-- doivent être invalidés avant que l'adresse de connexion soit modifiée.
CREATE FUNCTION auth_invalidate_pending_invitation(p_user uuid, p_org uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_temp AS $$
BEGIN
    IF p_org IS NULL OR p_org IS DISTINCT FROM app_current_tenant() THEN RETURN false; END IF;
    PERFORM 1 FROM app_user WHERE id = p_user AND organization_id = p_org AND invitation_pending FOR UPDATE;
    IF NOT FOUND THEN RETURN false; END IF;
    UPDATE auth_token SET used_at = now() WHERE user_id = p_user AND used_at IS NULL;
    RETURN true;
END $$;
REVOKE ALL ON FUNCTION auth_invalidate_pending_invitation(uuid, uuid) FROM PUBLIC;
DO $$
DECLARE app_role text := coalesce(current_setting('app.db_role', true), 'mbotaay_app');
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = app_role) THEN
        EXECUTE format('GRANT EXECUTE ON FUNCTION auth_invalidate_pending_invitation(uuid, uuid) TO %I', app_role);
    END IF;
END $$;
