package sn.mbotaay.domain;

import java.util.Objects;

/**
 * Règle de pénalité de retard d'une tontine (stockée en JSONB).
 *
 * @param type       FIXED (montant en FCFA) ou PERCENT (points de base du reste dû : 100 = 1 %)
 * @param value      montant FCFA ou points de base, selon le type
 * @param period     ONCE (une seule fois), DAILY (par jour de retard), WEEKLY (par semaine entamée)
 * @param graceDays  jours de tolérance après l'échéance
 * @param maxPeriods nombre maximal de périodes facturées (0 = illimité)
 */
public record PenaltyRule(Type type, long value, Period period, int graceDays, int maxPeriods) {

    public enum Type { FIXED, PERCENT }
    public enum Period { ONCE, DAILY, WEEKLY }

    public PenaltyRule {
        Objects.requireNonNull(type, "type obligatoire");
        Objects.requireNonNull(period, "period obligatoire");
        if (value < 0 || graceDays < 0 || maxPeriods < 0) {
            throw new IllegalArgumentException("Les valeurs d'une règle de pénalité ne peuvent pas être négatives");
        }
    }
}
