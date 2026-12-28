package sn.mbotaay.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;

/** Périodes calendaires complètes calculées selon l'heure locale de Dakar. */
public final class ScheduledReportPeriod {
    public static final ZoneId ZONE = ZoneId.of("Africa/Dakar");
    private ScheduledReportPeriod() {}
    public record Period(LocalDate start, LocalDate end, String key) {}

    public static Period completed(String frequency, LocalDate today) {
        return switch (frequency) {
            case "WEEKLY" -> {
                LocalDate end = today.with(java.time.DayOfWeek.MONDAY).minusDays(1);
                yield new Period(end.minusDays(6), end, end.toString().substring(0, 10));
            }
            case "MONTHLY" -> {
                LocalDate end = today.withDayOfMonth(1).minusDays(1);
                yield new Period(end.withDayOfMonth(1), end, end.toString().substring(0, 7));
            }
            case "YEARLY" -> {
                LocalDate end = today.withDayOfYear(1).minusDays(1);
                yield new Period(end.withDayOfYear(1), end, Integer.toString(end.getYear()));
            }
            default -> throw new IllegalArgumentException("Fréquence de rapport invalide.");
        };
    }

    public static Instant nextRun(String frequency, Instant now) {
        var local = now.atZone(ZONE);
        var date = local.toLocalDate();
        var next = switch (frequency) {
            case "WEEKLY" -> date.with(TemporalAdjusters.next(java.time.DayOfWeek.MONDAY));
            case "MONTHLY" -> date.with(TemporalAdjusters.firstDayOfNextMonth());
            case "YEARLY" -> date.with(TemporalAdjusters.firstDayOfNextYear());
            default -> throw new IllegalArgumentException("Fréquence de rapport invalide.");
        };
        return next.atTime(8, 0).atZone(ZONE).toInstant();
    }
}
