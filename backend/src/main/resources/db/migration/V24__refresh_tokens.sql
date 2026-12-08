-- Jetons de renouvellement opaques, rotatifs et stockés uniquement sous forme d'empreinte.
CREATE TABLE auth_refresh_token (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    family_id        UUID NOT NULL DEFAULT gen_random_uuid(),
    user_id          UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    token_version    INTEGER NOT NULL,
    token_hash       TEXT NOT NULL UNIQUE,
    expires_at       TIMESTAMPTZ NOT NULL,
    used_at          TIMESTAMPTZ,
    revoked_at       TIMESTAMPTZ,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_auth_refresh_family ON auth_refresh_token(family_id);
CREATE INDEX idx_auth_refresh_user ON auth_refresh_token(user_id, created_at DESC);

-- Émission réservée aux comptes actifs dont la version de session correspond.
CREATE FUNCTION auth_issue_refresh(p_user uuid, p_version integer, p_hash text, p_ttl_days integer)
RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_temp AS $$
BEGIN
    IF p_ttl_days < 1 OR p_ttl_days > 90 OR NOT EXISTS (
        SELECT 1 FROM app_user u LEFT JOIN organization o ON o.id = u.organization_id
         WHERE u.id = p_user AND u.token_version = p_version AND u.status = 'ACTIVE'
           AND NOT u.must_change_password AND (o.id IS NULL OR o.status = 'ACTIVE')
    ) THEN
        RETURN false;
    END IF;
    INSERT INTO auth_refresh_token(user_id, token_version, token_hash, expires_at)
    VALUES (p_user, p_version, p_hash, now() + make_interval(days => p_ttl_days));
    IF random() < 0.01 THEN
        DELETE FROM auth_refresh_token WHERE created_at < now() - interval '90 days';
    END IF;
    RETURN true;
END $$;
REVOKE ALL ON FUNCTION auth_issue_refresh(uuid, integer, text, integer) FROM PUBLIC;

-- Rotation à usage unique. Une réutilisation d'un jeton déjà consommé révoque la famille
-- et incrémente la version du compte pour invalider aussi les jetons d'accès déjà émis.
CREATE FUNCTION auth_rotate_refresh(p_old_hash text, p_new_hash text, p_ttl_days integer)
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

    SELECT u INTO account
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
REVOKE ALL ON FUNCTION auth_rotate_refresh(text, text, integer) FROM PUBLIC;

CREATE FUNCTION auth_revoke_refresh(p_hash text)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_temp AS $$
DECLARE family uuid;
BEGIN
    SELECT family_id INTO family FROM auth_refresh_token
     WHERE token_hash = p_hash AND revoked_at IS NULL FOR UPDATE;
    IF family IS NOT NULL THEN
        UPDATE auth_refresh_token SET revoked_at = now()
         WHERE family_id = family AND revoked_at IS NULL;
    END IF;
END $$;
REVOKE ALL ON FUNCTION auth_revoke_refresh(text) FROM PUBLIC;

DO $$
DECLARE app_role text := coalesce(current_setting('app.db_role', true), 'mbotaay_app');
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = app_role) THEN
        EXECUTE format('REVOKE ALL ON auth_refresh_token FROM %I', app_role);
        EXECUTE format('GRANT EXECUTE ON FUNCTION auth_issue_refresh(uuid, integer, text, integer) TO %I', app_role);
        EXECUTE format('GRANT EXECUTE ON FUNCTION auth_rotate_refresh(text, text, integer) TO %I', app_role);
        EXECUTE format('GRANT EXECUTE ON FUNCTION auth_revoke_refresh(text) TO %I', app_role);
    ELSE
        RAISE NOTICE 'Rôle % absent : droits non appliqués (à rejouer après sa création).', app_role;
    END IF;
END $$;
