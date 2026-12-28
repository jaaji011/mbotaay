-- =====================================================================
-- V9 : double authentification (TOTP) et codes de secours
-- =====================================================================
-- Le secret TOTP est CHIFFRÉ par l'application (AES-GCM) : il doit être relisible pour vérifier les codes,
-- donc il ne peut pas être haché. Les codes de secours, eux, sont seulement des empreintes (HMAC).
ALTER TABLE app_user ADD COLUMN totp_secret_enc        TEXT;
ALTER TABLE app_user ADD COLUMN totp_enabled           BOOLEAN NOT NULL DEFAULT false;
-- Dernier pas de temps accepté : un même code ne peut pas être rejoué.
ALTER TABLE app_user ADD COLUMN totp_last_step         BIGINT  NOT NULL DEFAULT 0;
-- Empreintes des codes de secours restants, séparées par des virgules (un code utilisé est retiré).
ALTER TABLE app_user ADD COLUMN recovery_code_hashes   TEXT    NOT NULL DEFAULT '';
ALTER TABLE app_user ADD CONSTRAINT chk_totp_secret CHECK (NOT totp_enabled OR totp_secret_enc IS NOT NULL);

-- La fonction de connexion indique si une seconde étape est exigée (type de retour modifié : on la recrée).
DROP FUNCTION auth_find_user(text);
CREATE FUNCTION auth_find_user(p_email text)
RETURNS TABLE (id uuid, organization_id uuid, password_hash text, role text, full_name text, status text,
               org_status text, must_change_password boolean, token_version integer, totp_enabled boolean)
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public, pg_temp AS $$
    SELECT u.id, u.organization_id, u.password_hash, u.role, u.full_name, u.status, o.status,
           u.must_change_password, u.token_version, u.totp_enabled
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
