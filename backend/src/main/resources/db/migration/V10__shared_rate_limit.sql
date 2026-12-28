-- =====================================================================
-- V10 : limitation des tentatives PARTAGÉE entre toutes les instances du backend
-- =====================================================================
-- Les événements sont stockés ici (et non plus en mémoire) : plusieurs instances voient les mêmes compteurs et
-- un redémarrage ne remet rien à zéro. Le temps est celui de PostgreSQL (pas de décalage d'horloge entre instances).
-- Table fermée au rôle applicatif ; tout passe par des fonctions SECURITY DEFINER (même principe que auth_token).
CREATE TABLE rate_event (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    bucket     TEXT        NOT NULL,          -- login_ip, login_account, forgot, reset, register, twofactor, twofactor_ip
    key        TEXT        NOT NULL,          -- adresse IP, « ip|e-mail », identifiant de compte...
    at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    max_events INTEGER     NOT NULL,          -- limite en vigueur quand l'événement a été enregistré
    window_s   INTEGER     NOT NULL
);
CREATE INDEX idx_rate_event_key ON rate_event(bucket, key, at);

-- Secondes à attendre avant de pouvoir réessayer (0 = pas bloqué). Lecture seule.
CREATE FUNCTION rate_retry_after(p_bucket text, p_key text, p_max integer, p_window integer)
RETURNS integer LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public, pg_temp AS $$
    SELECT coalesce((
        SELECT greatest(1, ceil(extract(epoch FROM (min(at) + make_interval(secs => p_window) - now())))::integer)
        FROM (SELECT at FROM rate_event
              WHERE bucket = p_bucket AND key = p_key AND at > now() - make_interval(secs => p_window)
              ORDER BY at DESC LIMIT p_max) last_events
        HAVING count(*) >= p_max
    ), 0)
$$;

-- Enregistre un événement (un échec). Nettoie les événements périmés de cette clé, et de temps en temps ceux de tout le monde.
CREATE FUNCTION rate_record(p_bucket text, p_key text, p_max integer, p_window integer)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_temp AS $$
BEGIN
    PERFORM pg_advisory_xact_lock(hashtextextended(p_bucket || '|' || p_key, 0));
    DELETE FROM rate_event WHERE bucket = p_bucket AND key = p_key AND at <= now() - make_interval(secs => p_window);
    INSERT INTO rate_event(bucket, key, max_events, window_s) VALUES (p_bucket, p_key, p_max, p_window);
    IF random() < 0.01 THEN
        DELETE FROM rate_event WHERE at < now() - interval '1 day';
    END IF;
END $$;

-- Vérifie ET enregistre en une seule opération atomique (routes où chaque appel compte).
-- Renvoie 0 si l'appel est accepté (et compté), sinon le nombre de secondes d'attente (rien n'est compté).
CREATE FUNCTION rate_hit(p_bucket text, p_key text, p_max integer, p_window integer)
RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_temp AS $$
DECLARE wait integer;
BEGIN
    PERFORM pg_advisory_xact_lock(hashtextextended(p_bucket || '|' || p_key, 0));
    wait := rate_retry_after(p_bucket, p_key, p_max, p_window);
    IF wait > 0 THEN
        RETURN wait;
    END IF;
    PERFORM rate_record(p_bucket, p_key, p_max, p_window);
    RETURN 0;
END $$;

CREATE FUNCTION rate_clear(p_bucket text, p_key text)
RETURNS void LANGUAGE sql SECURITY DEFINER SET search_path = public, pg_temp AS $$
    DELETE FROM rate_event WHERE bucket = p_bucket AND key = p_key
$$;

-- Blocages en cours qui concernent les comptes d'UNE association (jamais ceux d'une autre) :
--   login_account : échecs de connexion sur l'e-mail d'un de ses utilisateurs (clé « ip|e-mail »)
--   twofactor     : codes de double authentification faux sur un de ses utilisateurs (clé = identifiant du compte)
CREATE FUNCTION rate_blocked_for_org(p_org uuid)
RETURNS TABLE (bucket text, key text, full_name text, email text, ip text, attempts integer, last_at timestamptz, retry_after integer)
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public, pg_temp AS $$
    SELECT g.bucket, g.key, u.full_name, u.email,
           CASE WHEN g.bucket = 'login_account' THEN split_part(g.key, '|', 1) END,
           g.attempts, g.last_at, rate_retry_after(g.bucket, g.key, g.max_events, g.window_s)
    FROM (SELECT e.bucket, e.key, e.max_events, e.window_s, count(*)::integer AS attempts, max(e.at) AS last_at
          FROM rate_event e
          WHERE e.bucket IN ('login_account', 'twofactor') AND e.at > now() - make_interval(secs => e.window_s)
          GROUP BY e.bucket, e.key, e.max_events, e.window_s
          HAVING count(*) >= e.max_events) g
    JOIN app_user u ON u.organization_id = p_org
        AND ((g.bucket = 'login_account' AND lower(u.email) = lower(substr(g.key, strpos(g.key, '|') + 1)))
          OR (g.bucket = 'twofactor' AND u.id::text = g.key))
    ORDER BY g.last_at DESC
$$;

-- Lève un blocage, seulement s'il concerne un compte de cette association. Renvoie le nombre d'événements effacés.
CREATE FUNCTION rate_unblock_for_org(p_org uuid, p_bucket text, p_key text)
RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_temp AS $$
DECLARE n integer;
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM app_user u WHERE u.organization_id = p_org
          AND ((p_bucket = 'login_account' AND lower(u.email) = lower(substr(p_key, strpos(p_key, '|') + 1)))
            OR (p_bucket = 'twofactor' AND u.id::text = p_key))) THEN
        RETURN 0;
    END IF;
    DELETE FROM rate_event WHERE bucket = p_bucket AND key = p_key;
    GET DIAGNOSTICS n = ROW_COUNT;
    RETURN n;
END $$;

REVOKE ALL ON FUNCTION rate_retry_after(text, text, integer, integer) FROM PUBLIC;
REVOKE ALL ON FUNCTION rate_record(text, text, integer, integer) FROM PUBLIC;
REVOKE ALL ON FUNCTION rate_hit(text, text, integer, integer) FROM PUBLIC;
REVOKE ALL ON FUNCTION rate_clear(text, text) FROM PUBLIC;
REVOKE ALL ON FUNCTION rate_blocked_for_org(uuid) FROM PUBLIC;
REVOKE ALL ON FUNCTION rate_unblock_for_org(uuid, text, text) FROM PUBLIC;

DO $$
DECLARE app_role text := coalesce(current_setting('app.db_role', true), 'mbotaay_app');
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = app_role) THEN
        EXECUTE format('GRANT EXECUTE ON FUNCTION rate_retry_after(text, text, integer, integer) TO %I', app_role);
        EXECUTE format('GRANT EXECUTE ON FUNCTION rate_record(text, text, integer, integer) TO %I', app_role);
        EXECUTE format('GRANT EXECUTE ON FUNCTION rate_hit(text, text, integer, integer) TO %I', app_role);
        EXECUTE format('GRANT EXECUTE ON FUNCTION rate_clear(text, text) TO %I', app_role);
        EXECUTE format('GRANT EXECUTE ON FUNCTION rate_blocked_for_org(uuid) TO %I', app_role);
        EXECUTE format('GRANT EXECUTE ON FUNCTION rate_unblock_for_org(uuid, text, text) TO %I', app_role);
        EXECUTE format('REVOKE ALL ON rate_event FROM %I', app_role);
    ELSE
        RAISE NOTICE 'Rôle % absent : droits non appliqués (à rejouer après sa création).', app_role;
    END IF;
END $$;
