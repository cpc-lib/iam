package cc.ivera.iam.identity.domain.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Pure domain service calculating leave working days (Monday through Friday inclusive,
 * excluding Saturday and Sunday).
 */
public final class WorkingDaysCalculator {

    private WorkingDaysCalculator() {
    }

    public static int calculate(LocalDate startDate, LocalDate endDate) {
        Objects.requireNonNull(startDate, "startDate must not be null");
        Objects.requireNonNull(endDate, "endDate must not be null");
        if (endDate.isBefore(startDate)) {
            throw new IllegalArgumentException("endDate must not be before startDate");
        }
        int workingDays = 0;
        LocalDate cursor = startDate;
        while (!cursor.isAfter(endDate)) {
            DayOfWeek day = cursor.getDayOfWeek();
            if (day != DayOfWeek.SATURDAY && day != DayOfWeek.SUNDAY) {
                workingDays++;
            }
            cursor = cursor.plusDays(1);
        }
        return workingDays;
    }
}
