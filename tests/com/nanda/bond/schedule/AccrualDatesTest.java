package com.nanda.bond.schedule;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class AccrualDatesTest {

    private static LocalDate d(int y, int m, int day) {
        return LocalDate.of(y, m, day);
    }

    @Test
    void agreeWithGenerateForRandomBonds() {
        Random rnd = new Random(31);
        for (int i = 0; i < 1500; i++) {
            LocalDate issue = d(2000, 1, 1).plusDays(rnd.nextInt(8000));
            LocalDate maturity = issue.plusDays(1 + rnd.nextInt(365 * 30));
            Frequency f = Frequency.values()[rnd.nextInt(4)];
            String ctx = issue + " -> " + maturity + " " + f;

            List<LocalDate> dates = ScheduleGenerator.accrualDates(issue, maturity, f);
            List<CouponPeriod> periods = ScheduleGenerator.generate(issue, maturity, f,
                    BusinessDayConvention.FOLLOWING, HolidayCalendar.weekendsOnly());

            assertEquals(periods.size() + 1, dates.size(), ctx);
            assertEquals(issue, dates.get(0), ctx);
            assertEquals(maturity, dates.get(dates.size() - 1), ctx);
            for (int k = 0; k < periods.size(); k++) {
                assertEquals(periods.get(k).accrualStart(), dates.get(k), ctx);
                assertEquals(periods.get(k).accrualEnd(), dates.get(k + 1), ctx);
                assertTrue(dates.get(k + 1).isAfter(dates.get(k)), "strictly increasing " + ctx);
            }
        }
    }

    @Test
    void invalidInputsAreRejected() {
        assertThrows(NullPointerException.class,
                () -> ScheduleGenerator.accrualDates(null, d(2025, 1, 1), Frequency.ANNUAL));
        assertThrows(NullPointerException.class,
                () -> ScheduleGenerator.accrualDates(d(2024, 1, 1), d(2025, 1, 1), null));
        assertThrows(IllegalArgumentException.class,
                () -> ScheduleGenerator.accrualDates(d(2025, 1, 1), d(2025, 1, 1), Frequency.ANNUAL));
    }

    @Test
    void returnedListIsUnmodifiable() {
        List<LocalDate> dates = ScheduleGenerator.accrualDates(d(2024, 1, 15), d(2026, 1, 15), Frequency.ANNUAL);
        assertThrows(UnsupportedOperationException.class, () -> dates.add(d(2030, 1, 1)));
    }
}