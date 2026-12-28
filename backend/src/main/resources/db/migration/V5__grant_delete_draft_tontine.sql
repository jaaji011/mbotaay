-- =====================================================================
-- V5 : suppression physique autorisée UNIQUEMENT pour une tontine (brouillon) et ses participants.
-- Aucune donnée financière n'est supprimable : payment, payout, installment, ledger_entry, audit_log
-- restent sans droit DELETE (voir V3). Le service refuse de supprimer une tontine qui en contient.
-- =====================================================================
DO $$
DECLARE app_role text := coalesce(current_setting('app.db_role', true), 'mbotaay_app');
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = app_role) THEN
        RAISE NOTICE 'Rôle % absent : droits non appliqués (à rejouer après sa création).', app_role;
        RETURN;
    END IF;
    EXECUTE format('GRANT DELETE ON tontine, tontine_participant TO %I', app_role);
END $$;
