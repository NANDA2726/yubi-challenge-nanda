package com.nanda.bond.schedule;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Random;

import static com.nanda.bond.schedule.BusinessDayConvention.*;
import static org.junit.jupiter.api.Assertions.*;

class BusinessDayConventionTest {

    private static final HolidayCalendar WEEKENDS = HolidayCalendar.weekendsOnly();

    private static LocalDate d(int y, int m, int day) {
        return LocalDate.of(y, m, day);
    }

    @Test
    void businessDayIsNeverMoved() {
        LocalDate wednesday = d(2024, 6, 12);
        for (BusinessDayConvention c : values()) {
            assertEquals(wednesday, c.adjust(wednesday, WEEKENDS), c.name());
        }
    }

    @Test
    void saturdayRollsAccordingToConvention() {
        LocalDate saturday = d(2024, 6, 15);
        assertEquals(saturday, UNADJUSTED.adjust(saturday, WEEKENDS));
        assertEquals(d(2024, 6, 17), FOLLOWING.adjust(saturday, WEEKENDS));
        assertEquals(d(2024, 6, 17), MODIFIED_FOLLOWING.adjust(saturday, WEEKENDS));
        assertEquals(d(2024, 6, 14), PRECEDING.adjust(saturday, WEEKENDS));
    }

    @Test
    void modifiedFollowingDoesNotCrossMonthEnd() {
        LocalDate saturdayMonthEnd = d(2024, 8, 31);
        assertEquals(d(2024, 9, 2), FOLLOWING.adjust(saturdayMonthEnd, WEEKENDS));
        assertEquals(d(2024, 8, 30), MODIFIED_FOLLOWING.adjust(saturdayMonthEnd, WEEKENDS));
    }

    @Test
    void holidaysAreSkippedLikeWeekends() {
        HolidayCalendar cal = HolidayCalendar.withHolidays(List.of(d(2024, 6, 14), d(2024, 6, 17)));
        LocalDate saturday = d(2024, 6, 15);
        assertEquals(d(2024, 6, 18), FOLLOWING.adjust(saturday, cal));
        assertEquals(d(2024, 6, 13), PRECEDING.adjust(saturday, cal));
    }

    @Test
    void calendarWithNoBusinessDaysIsRejected() {
        HolidayCalendar never = x -> false;
        assertThrows(IllegalStateException.class, () -> FOLLOWING.adjust(d(2024, 6, 15), never));
        assertThrows(IllegalStateException.class, () -> PRECEDING.adjust(d(2024, 6, 15), never));
        assertThrows(IllegalStateException.class, () -> MODIFIED_FOLLOWING.adjust(d(2024, 6, 15), never));
    }

    @Test
    void adjustedDateIsAlwaysBusinessDay_andAdjustingIsIdempotent() {
        Random rnd = new Random(11);
        java.util.List<LocalDate> hol = new java.util.ArrayList<>();
        for (int i = 0; i < 80; i++) {
            hol.add(d(2000, 1, 1).plusDays(rnd.nextInt(9000)));
        }
        HolidayCalendar cal = HolidayCalendar.withHolidays(hol);
        for (int i = 0; i < 3000; i++) {
            LocalDate date = d(2000, 1, 1).plusDays(rnd.nextInt(9000));
            for (BusinessDayConvention c : new BusinessDayConvention[]{FOLLOWING, MODIFIED_FOLLOWING, PRECEDING}) {
                LocalDate once = c.adjust(date, cal);
                assertTrue(cal.isBusinessDay(once), c + " " + date);
                assertEquals(once, c.adjust(once, cal), c + " idempotent " + date);
            }
        }
    }
}