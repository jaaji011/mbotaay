-- Assign each app_user column to the matching field of the PL/pgSQL row variable.
-- SELECT u INTO account assigns one composite value and can fail while casting it to UUID.
CREATE OR REPLACE FUNCTION auth_rotate_refresh(p_old_hash text, p_new_hash text, p_ttl_days integer)
RETURNS TABLE(session_user_id uuid, organization_id uuid, role text, full_name text,
              token_version integer, must_change_password boolean)
LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_temp AS $$
DECLARE
    old_token auth_refresh_token%ROWTYPE;
    account app_user%ROWTYPE;
    org_status text;
    revoked_count integer;
BEGIN
    SELECT * INTO old_token FROM auth_refresh_token WHERE token_hash = p_old_hash FOR UPDATE;
    IF NOT FOUND THEN RETURN; END IF;
    IF old_token.revoked_at IS NOT NULL THEN RETURN; END IF;

    IF old_token.used_at IS NOT NULL THEN
        UPDATE auth_refresh_token SET revoked_at = now()
         WHERE family_id = old_token.family_id AND revoked_at IS NULL;
        GET DIAGNOSTICS revoked_count = ROW_COUNT;
        IF revoked_count > 0 THEN
            UPDATE app_user SET token_version = token_version + 1 WHERE id = old_token.user_id;
        END IF;
        RETURN;
    END IF;

    IF old_token.expires_at <= now() OR p_ttl_days < 1 OR p_ttl_days > 90 THEN
        UPDATE auth_refresh_token SET revoked_at = now() WHERE id = old_token.id;
        RETURN;
    END IF;

    SELECT u.* INTO account
      FROM app_user u
     WHERE u.id = old_token.user_id FOR UPDATE;
    IF NOT FOUND THEN
        UPDATE auth_refresh_token SET revoked_at = now()
         WHERE family_id = old_token.family_id AND revoked_at IS NULL;
        RETURN;
    END IF;
    IF account.organization_id IS NOT NULL THEN
        SELECT o.status INTO org_status FROM organization o WHERE o.id = account.organization_id;
    END IF;
    IF account.status <> 'ACTIVE' OR account.must_change_password
       OR account.token_version <> old_token.token_version
       OR (account.organization_id IS NOT NULL AND org_status <> 'ACTIVE') THEN
        UPDATE auth_refresh_token SET revoked_at = now()
         WHERE family_id = old_token.family_id AND revoked_at IS NULL;
        RETURN;
    END IF;

    UPDATE auth_refresh_token SET used_at = now() WHERE id = old_token.id;
    INSERT INTO auth_refresh_token(family_id, user_id, token_version, token_hash, expires_at)
    VALUES (old_token.family_id, account.id, account.token_version, p_new_hash,
            now() + make_interval(days => p_ttl_days));
    RETURN QUERY SELECT account.id, account.organization_id, account.role, account.full_name,
                        account.token_version, account.must_change_password;
END $$;
