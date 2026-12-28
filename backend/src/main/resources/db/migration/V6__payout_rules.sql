-- =====================================================================
-- V6 : règles des distributions (tours de bénéficiaires)
-- =====================================================================

-- Un cycle n'a qu'UNE distribution active ; une distribution annulée peut être replanifiée.
ALTER TABLE payout DROP CONSTRAINT payout_tontine_id_cycle_no_key;
CREATE UNIQUE INDEX uq_payout_active_cycle ON payout(tontine_id, cycle_no) WHERE status <> 'CANCELLED';

-- Cohérence du statut (défense en profondeur, en plus du service)
ALTER TABLE payout ADD CONSTRAINT chk_payout_validated
    CHECK (status NOT IN ('VALIDATED','PAID') OR validated_by IS NOT NULL);
ALTER TABLE payout ADD CONSTRAINT chk_payout_paid
    CHECK (status <> 'PAID' OR (distributed_xof IS NOT NULL AND distributed_at IS NOT NULL));

-- Le bénéficiaire, le cycle et le créateur ne changent jamais après la création.
CREATE FUNCTION payout_freeze_identity() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.tontine_id IS DISTINCT FROM OLD.tontine_id
       OR NEW.cycle_no IS DISTINCT FROM OLD.cycle_no
       OR NEW.beneficiary_member_id IS DISTINCT FROM OLD.beneficiary_member_id
       OR NEW.created_by IS DISTINCT FROM OLD.created_by THEN
        RAISE EXCEPTION 'Le bénéficiaire, le cycle et le créateur d''une distribution ne sont pas modifiables';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER trg_payout_freeze_identity BEFORE UPDATE ON payout
    FOR EACH ROW EXECUTE FUNCTION payout_freeze_identity();

-- Une distribution ne peut être inscrite qu'une fois au grand livre.
CREATE UNIQUE INDEX uq_ledger_one_payout_entry ON ledger_entry(payout_id) WHERE entry_type = 'PAYOUT';
