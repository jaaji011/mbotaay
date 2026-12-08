-- =====================================================================
-- V8 : révocation des sessions, invitations / réinitialisation par lien, comptes membre
-- =====================================================================

-- Révocation immédiate : chaque jeton porte la version du compte ; l'incrémenter invalide tous les jetons émis.
ALTER TABLE app_user ADD COLUMN token_version INTEGER NOT NULL DEFAULT 0;
-- Vrai tant qu'un utilisateur invité par e-mail n'a pas choisi son mot de passe.
ALTER TABLE app_user ADD COLUMN invitation_pending BOOLEAN NOT NULL DEFAULT false;

-- Un compte ne peut être relié qu'à UNE fiche membre.
CREATE UNIQUE INDEX uq_member_user ON member(user_id) WHERE user_id IS NOT NULL;

-- Jetons à usage unique (invitation, mot de passe oublié). Seul le HACHÉ est stocké : une fuite de la base
-- ne donne aucun lien utilisable. Table fermée au rôle applicatif : tout passe par les fonctions ci-dessous.
CREATE TABLE auth_token (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    token_hash  TEXT NOT NULL UNIQUE,
    purpose     TEXT NOT NULL CHECK (purpose IN ('INVITE','RESET')),
    expires_at  TIMESTAMPTZ NOT NULL,
    used_at     TIMESTAMPTZ,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_auth_token_user ON auth_token(user_id, purpose, created_at DESC);

-- Connexion : la fonction renvoie aussi la version de jeton (type de retour modifié : on la recrée).
DROP FUNCTION auth_find_user(text);
CREATE FUNCTION auth_find_user(p_email text)
RETURNS TABLE (id uuid, organization_id uuid, password_hash text, role text, full_name text, status text,
               org_status text, must_change_password boolean, token_version integer)
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public, pg_temp AS $$
    SELECT u.id, u.organization_id, u.password_hash, u.role, u.full_name, u.status, o.status,
           u.must_change_password, u.token_version
    FROM app_user u LEFT JOIN organization o ON o.id = u.organization_id
    WHERE lower(u.email) = lower(p_email)
$$;
REVOKE ALL ON FUNCTION auth_find_user(text) FROM PUBLIC;

-- Validation d'un jeton à CHAQUE requête : version, statut du compte et de l'association.
CREATE FUNCTION auth_session(p_user uuid)
RETURNS TABLE (token_version integer, status text, org_status text)
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public, pg_temp AS $$
    SELECT u.token_version, u.status, o.status
    FROM app_user u LEFT JOIN organization o ON o.id = u.organization_id
    WHERE u.id = p_user
$$;
REVOKE ALL ON FUNCTION auth_session(uuid) FROM PUBLIC;

-- Émet un jeton (hash fourni par le serveur). Refuse (false) si le compte n'est pas actif, ou si un jeton de même
-- type a déjà été émis il y a moins d'une minute (anti-spam d'e-mails). Les anciens jetons non utilisés sont annulés.
CREATE FUNCTION auth_issue_token(p_user uuid, p_hash text, p_purpose text, p_ttl_minutes integer)
RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_temp AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM app_user u LEFT JOIN organization o ON o.id = u.organization_id
                   WHERE u.id = p_user AND u.status = 'ACTIVE' AND (o.id IS NULL OR o.status = 'ACTIVE')) THEN
        RETURN false;
    END IF;
    IF EXISTS (SELECT 1 FROM auth_token WHERE user_id = p_user AND purpose = p_purpose AND used_at IS NULL
               AND created_at > now() - interval '1 minute') THEN
        RETURN false;
    END IF;
    UPDATE auth_token SET used_at = now() WHERE user_id = p_user AND purpose = p_purpose AND used_at IS NULL;
    INSERT INTO auth_token(user_id, token_hash, purpose, expires_at)
    VALUES (p_user, p_hash, p_purpose, now() + make_interval(mins => p_ttl_minutes));
    RETURN true;
END $$;
REVOKE ALL ON FUNCTION auth_issue_token(uuid, text, text, integer) FROM PUBLIC;

-- Consomme un jeton ET change le mot de passe, en une seule opération atomique.
-- Renvoie le compte concerné, ou rien si le jeton est inconnu, déjà utilisé ou expiré.
CREATE FUNCTION auth_consume_token(p_hash text, p_password_hash text)
RETURNS TABLE (user_id uuid, organization_id uuid, role text, full_name text)
LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_temp AS $$
DECLARE t auth_token%ROWTYPE;
BEGIN
    SELECT * INTO t FROM auth_token WHERE token_hash = p_hash AND used_at IS NULL AND expires_at > now() FOR UPDATE;
    IF NOT FOUND THEN
        RETURN;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM app_user u LEFT JOIN organization o ON o.id = u.organization_id
                   WHERE u.id = t.user_id AND u.status = 'ACTIVE' AND (o.id IS NULL OR o.status = 'ACTIVE')) THEN
        RETURN;
    END IF;
    UPDATE auth_token SET used_at = now() WHERE id = t.id;
    RETURN QUERY
        UPDATE app_user u
           SET password_hash = p_password_hash, must_change_password = false, invitation_pending = false,
               token_version = u.token_version + 1
         WHERE u.id = t.user_id
        RETURNING u.id, u.organization_id, u.role, u.full_name;
END $$;
REVOKE ALL ON FUNCTION auth_consume_token(text, text) FROM PUBLIC;

-- Droits du rôle applicatif (même logique que V3 : conditionnel si le rôle n'existe pas encore).
DO $$
DECLARE app_role text := coalesce(current_setting('app.db_role', true), 'mbotaay_app');
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = app_role) THEN
        EXECUTE format('GRANT EXECUTE ON FUNCTION auth_find_user(text) TO %I', app_role);
        EXECUTE format('GRANT EXECUTE ON FUNCTION auth_session(uuid) TO %I', app_role);
        EXECUTE format('GRANT EXECUTE ON FUNCTION auth_issue_token(uuid, text, text, integer) TO %I', app_role);
        EXECUTE format('GRANT EXECUTE ON FUNCTION auth_consume_token(text, text) TO %I', app_role);
        EXECUTE format('REVOKE ALL ON auth_token FROM %I', app_role);
    ELSE
        RAISE NOTICE 'Rôle % absent : droits non appliqués (à rejouer après sa création).', app_role;
    END IF;
END $$;
