package sn.mbotaay.service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import sn.mbotaay.domain.PenaltyRule;

/** Calcul pur et déterministe des pénalités de retard (aucun accès base : facile à tester). */
public final class PenaltyCalculator {

    private PenaltyCalculator() {}

    /**
     * @param unpaidXof reste dû en FCFA
     * @param dueDate   date d'échéance
     * @param asOf      date de calcul
     * @param rule      règle de la tontine (peut être null : aucune pénalité)
     * @return pénalité en FCFA (0 si pas de retard au-delà de la tolérance)
     */
    public static long compute(long unpaidXof, LocalDate dueDate, LocalDate asOf, PenaltyRule rule) {
        if (rule == null || unpaidXof <= 0) {
            return 0;
        }
        long lateDays = ChronoUnit.DAYS.between(dueDate, asOf) - rule.graceDays();
        if (lateDays <= 0) {
            return 0;
        }
        long periods = switch (rule.period()) {
            case ONCE -> 1;
            case DAILY -> lateDays;
            case WEEKLY -> (lateDays + 6) / 7;   // semaine entamée = semaine due
        };
        if (rule.maxPeriods() > 0) {
            periods = Math.min(periods, rule.maxPeriods());
        }
        long perPeriod = switch (rule.type()) {
            case FIXED -> rule.value();
            case PERCENT -> Math.multiplyExact(unpaidXof, rule.value()) / 10_000;   // points de base
        };
        return Math.multiplyExact(perPeriod, periods);
    }
}
