package sn.mbotaay.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import sn.mbotaay.domain.Enums.PenaltyStatus;
import sn.mbotaay.domain.PenaltyRule;

class PenaltyRulesTest {
    private final PenaltyRule rule = new PenaltyRule(PenaltyRule.Type.FIXED, 500, PenaltyRule.Period.DAILY, 2, 0);
    private final LocalDate due = LocalDate.of(2026, 1, 1);

    @Test
    void lateDaysRespectGracePeriod() {
        assertEquals(0, PenaltyRules.lateDays(due, due.plusDays(2), rule));
        assertEquals(3, PenaltyRules.lateDays(due, due.plusDays(5), rule));
        assertEquals(0, PenaltyRules.lateDays(due, due, null));
    }

    @Test
    void planOnlyTouchesProposals() {
        assertEquals(PenaltyRules.Action.CREATE, PenaltyRules.plan(null, 1500));
        assertEquals(PenaltyRules.Action.REFRESH, PenaltyRules.plan(PenaltyStatus.PROPOSED, 2000));
        assertEquals(PenaltyRules.Action.NONE, PenaltyRules.plan(PenaltyStatus.APPLIED, 2000));
        assertEquals(PenaltyRules.Action.NONE, PenaltyRules.plan(PenaltyStatus.EXEMPTION_REQUESTED, 2000));
        assertEquals(PenaltyRules.Action.NONE, PenaltyRules.plan(PenaltyStatus.EXEMPTED, 2000));
        assertEquals(PenaltyRules.Action.NONE, PenaltyRules.plan(null, 0));
    }

    @Test
    void guards() {
        assertThrows(RuntimeException.class, () -> PenaltyRules.requireProposed(PenaltyStatus.APPLIED));
        assertThrows(RuntimeException.class, () -> PenaltyRules.requireExemptionRequested(PenaltyStatus.PROPOSED));
        assertThrows(RuntimeException.class, () -> PenaltyRules.requireReason("ok"));
        assertThrows(RuntimeException.class, () -> PenaltyRules.requireReason(null));
        assertEquals("Hospitalisée", PenaltyRules.requireReason("  Hospitalisée "));
        UUID u = UUID.randomUUID();
        assertThrows(RuntimeException.class, () -> PenaltyRules.requireDifferentPerson(u, u));
        PenaltyRules.requireDifferentPerson(u, UUID.randomUUID());
    }

    @Test
    void calculatorAgrees() {
        assertEquals(1500, PenaltyCalculator.compute(10000, due, due.plusDays(5), rule));
    }
}
