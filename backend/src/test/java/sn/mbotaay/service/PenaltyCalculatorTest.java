package sn.mbotaay.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import sn.mbotaay.domain.PenaltyRule;
import sn.mbotaay.domain.PenaltyRule.Period;
import sn.mbotaay.domain.PenaltyRule.Type;

class PenaltyCalculatorTest {

    private static final LocalDate DUE = LocalDate.of(2026, 1, 1);

    @Test
    void noRuleOrNothingUnpaid_meansNoPenalty() {
        assertThat(PenaltyCalculator.compute(10_000, DUE, DUE.plusDays(30), null)).isZero();
        assertThat(PenaltyCalculator.compute(0, DUE, DUE.plusDays(30),
                new PenaltyRule(Type.FIXED, 500, Period.ONCE, 0, 0))).isZero();
    }

    @Test
    void notLateYet_meansNoPenalty() {
        var rule = new PenaltyRule(Type.FIXED, 500, Period.ONCE, 0, 0);
        assertThat(PenaltyCalculator.compute(10_000, DUE, DUE, rule)).isZero();
        assertThat(PenaltyCalculator.compute(10_000, DUE, DUE.minusDays(5), rule)).isZero();
    }

    @Test
    void fixedOnce_appliesOnceAfterGracePeriod() {
        var rule = new PenaltyRule(Type.FIXED, 500, Period.ONCE, 3, 0);
        assertThat(PenaltyCalculator.compute(10_000, DUE, DUE.plusDays(3), rule)).isZero();   // dans la tolérance
        assertThat(PenaltyCalculator.compute(10_000, DUE, DUE.plusDays(4), rule)).isEqualTo(500);
        assertThat(PenaltyCalculator.compute(10_000, DUE, DUE.plusDays(90), rule)).isEqualTo(500);
    }

    @Test
    void daily_isCappedByMaxPeriods() {
        var uncapped = new PenaltyRule(Type.FIXED, 100, Period.DAILY, 0, 0);
        var capped = new PenaltyRule(Type.FIXED, 100, Period.DAILY, 0, 5);
        assertThat(PenaltyCalculator.compute(10_000, DUE, DUE.plusDays(10), uncapped)).isEqualTo(1_000);
        assertThat(PenaltyCalculator.compute(10_000, DUE, DUE.plusDays(10), capped)).isEqualTo(500);
    }

    @Test
    void weekly_countsAnyStartedWeek() {
        var rule = new PenaltyRule(Type.FIXED, 200, Period.WEEKLY, 0, 0);
        assertThat(PenaltyCalculator.compute(10_000, DUE, DUE.plusDays(1), rule)).isEqualTo(200);
        assertThat(PenaltyCalculator.compute(10_000, DUE, DUE.plusDays(7), rule)).isEqualTo(200);
        assertThat(PenaltyCalculator.compute(10_000, DUE, DUE.plusDays(8), rule)).isEqualTo(400);
    }

    @Test
    void percent_isBasedOnWhatIsStillUnpaid() {
        var once = new PenaltyRule(Type.PERCENT, 500, Period.ONCE, 0, 0);          // 5 %
        var daily = new PenaltyRule(Type.PERCENT, 100, Period.DAILY, 0, 0);        // 1 % par jour
        assertThat(PenaltyCalculator.compute(10_000, DUE, DUE.plusDays(2), once)).isEqualTo(500);
        assertThat(PenaltyCalculator.compute(20_000, DUE, DUE.plusDays(3), daily)).isEqualTo(600);
        assertThat(PenaltyCalculator.compute(4_000, DUE, DUE.plusDays(3), daily)).isEqualTo(120);
    }

    @Test
    void invalidRule_isRejected() {
        assertThatThrownBy(() -> new PenaltyRule(Type.FIXED, -1, Period.ONCE, 0, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
