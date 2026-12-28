package sn.mbotaay.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class ScheduledReportPeriodTest {
    @Test void weeklyIsPreviousCompleteMondayToSunday() {
        var period=ScheduledReportPeriod.completed("WEEKLY",LocalDate.of(2026,12,24));
        assertEquals(LocalDate.of(2026,12,14),period.start());
        assertEquals(LocalDate.of(2026,12,20),period.end());
    }
    @Test void monthlyAndYearlyArePreviousCompletedPeriods() {
        assertEquals("2026-11",ScheduledReportPeriod.completed("MONTHLY",LocalDate.of(2026,12,24)).key());
        assertEquals("2025",ScheduledReportPeriod.completed("YEARLY",LocalDate.of(2026,12,24)).key());
    }
    @Test void nextRunUsesDakarLocalMorning() {
        var next=ScheduledReportPeriod.nextRun("MONTHLY",Instant.parse("2026-12-24T11:00:00Z"));
        assertEquals(Instant.parse("2027-01-01T08:00:00Z"),next);
    }
}
