package cc.ivera.iam.identity.domain.service;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class WorkingDaysCalculatorTest {

    @Test
    void calculatesThreeConsecutiveWeekdaysAsThreeWorkingDays() {
        // 2026-04-06 (Mon) to 2026-04-08 (Wed) -> 3 working days
        assertEquals(3, WorkingDaysCalculator.calculate(
                LocalDate.of(2026, 4, 6),
                LocalDate.of(2026, 4, 8)));
    }

    @Test
    void excludesSaturdayAndSundayWhenSpanningWeekend() {
        // 2026-04-10 (Fri) to 2026-04-14 (Tue) -> Fri, Mon, Tue = 3 working days (Sat & Sun excluded)
        assertEquals(3, WorkingDaysCalculator.calculate(
                LocalDate.of(2026, 4, 10),
                LocalDate.of(2026, 4, 14)));
    }

    @Test
    void returnsZeroForWeekendOnlyRange() {
        // 2026-04-11 (Sat) to 2026-04-12 (Sun) -> 0 working days
        assertEquals(0, WorkingDaysCalculator.calculate(
                LocalDate.of(2026, 4, 11),
                LocalDate.of(2026, 4, 12)));
    }

    @Test
    void rejectsEndDateBeforeStartDate() {
        assertThrows(IllegalArgumentException.class, () -> WorkingDaysCalculator.calculate(
                LocalDate.of(2026, 4, 10),
                LocalDate.of(2026, 4, 9)));
    }
}
