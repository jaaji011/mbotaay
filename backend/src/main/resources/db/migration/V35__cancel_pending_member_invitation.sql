-- Suppression limitée aux comptes membres dont l'invitation est encore en attente.
CREATE FUNCTION cancel_pending_member_invitation(p_user uuid, p_org uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_temp AS $$
BEGIN
    IF p_org IS NULL OR p_org IS DISTINCT FROM app_current_tenant() THEN RETURN false; END IF;
    PERFORM 1 FROM app_user WHERE id = p_user AND organization_id = p_org
        AND role = 'MEMBER' AND invitation_pending FOR UPDATE;
    IF NOT FOUND THEN RETURN false; END IF;
    UPDATE member SET user_id = NULL WHERE user_id = p_user AND organization_id = p_org;
    DELETE FROM app_user WHERE id = p_user AND organization_id = p_org;
    RETURN true;
END $$;
REVOKE ALL ON FUNCTION cancel_pending_member_invitation(uuid, uuid) FROM PUBLIC;
DO $$
DECLARE app_role text := coalesce(current_setting('app.db_role', true), 'mbotaay_app');
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = app_role) THEN
        EXECUTE format('GRANT EXECUTE ON FUNCTION cancel_pending_member_invitation(uuid, uuid) TO %I', app_role);
    END IF;
END $$;
