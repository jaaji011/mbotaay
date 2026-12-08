package sn.mbotaay.service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import sn.mbotaay.domain.Enums.PenaltyStatus;
import sn.mbotaay.domain.PenaltyRule;
import sn.mbotaay.service.Exceptions.BusinessRuleException;

/** Règles pures du cycle de vie d'une pénalité (sans accès base). */
public final class PenaltyRules {

    /** Ce que la tâche planifiée doit faire d'une échéance en retard. */
    public enum Action { CREATE, REFRESH, NONE }

    private PenaltyRules() {}

    /** Jours de retard au-delà de la tolérance (0 si pas encore pénalisable). */
    public static int lateDays(LocalDate dueDate, LocalDate today, PenaltyRule rule) {
        if (rule == null) {
            return 0;
        }
        return (int) Math.max(0, ChronoUnit.DAYS.between(dueDate, today) - rule.graceDays());
    }

    /**
     * @param existing état de la pénalité déjà enregistrée pour cette échéance, ou null
     * @param computedXof montant calculé aujourd'hui (0 = rien à facturer)
     */
    public static Action plan(PenaltyStatus existing, long computedXof) {
        if (computedXof <= 0) {
            return Action.NONE;
        }
        if (existing == null) {
            return Action.CREATE;
        }
        // Seule une pénalité encore PROPOSED suit le retard ; une pénalité validée, en demande d'exonération ou exonérée est figée.
        return existing == PenaltyStatus.PROPOSED ? Action.REFRESH : Action.NONE;
    }

    public static void requireProposed(PenaltyStatus s) {
        if (s != PenaltyStatus.PROPOSED) {
            throw new BusinessRuleException("Cette pénalité n'est plus en attente de validation.");
        }
    }

    public static void requireExemptionRequested(PenaltyStatus s) {
        if (s != PenaltyStatus.EXEMPTION_REQUESTED) {
            throw new BusinessRuleException("Aucune demande d'exonération n'est en attente pour cette pénalité.");
        }
    }

    public static String requireReason(String reason) {
        String r = reason == null ? "" : reason.trim();
        if (r.length() < 5) {
            throw new BusinessRuleException("Un motif d'au moins 5 caractères est obligatoire.");
        }
        return r;
    }

    /** Quatre yeux : la décision d'exonération revient à une autre personne que celle qui l'a demandée. */
    public static void requireDifferentPerson(UUID requester, UUID decider) {
        if (requester != null && requester.equals(decider)) {
            throw new BusinessRuleException("Une exonération doit être décidée par une autre personne que celle qui l'a demandée.");
        }
    }
}
