package com.nanda.bond.schedule;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class ScheduleGeneratorTest {

    private static final HolidayCalendar WEEKENDS = HolidayCalendar.weekendsOnly();

    private static LocalDate d(int y, int m, int day) {
        return LocalDate.of(y, m, day);
    }

    @Test
    void frequencyMonths() {
        assertEquals(12, Frequency.ANNUAL.months());
        assertEquals(6, Frequency.SEMI_ANNUAL.months());
        assertEquals(3, Frequency.QUARTERLY.months());
        assertEquals(1, Frequency.MONTHLY.months());
    }

    @Test
    void regularSemiAnnualSchedule() {
        List<CouponPeriod> p = ScheduleGenerator.generate(d(2024, 1, 15), d(2027, 1, 15),
                Frequency.SEMI_ANNUAL, BusinessDayConvention.UNADJUSTED, WEEKENDS);
        assertEquals(6, p.size());
        assertEquals(d(2024, 1, 15), p.get(0).accrualStart());
        assertEquals(d(2024, 7, 15), p.get(0).accrualEnd());
        assertEquals(d(2027, 1, 15), p.get(5).accrualEnd());
    }

    @Test
    void shortFirstStubWhenIssueIsOffCycle() {
        List<CouponPeriod> p = ScheduleGenerator.generate(d(2024, 3, 1), d(2026, 1, 15),
                Frequency.SEMI_ANNUAL, BusinessDayConvention.UNADJUSTED, WEEKENDS);
        assertEquals(4, p.size());
        assertEquals(d(2024, 3, 1), p.get(0).accrualStart());
        assertEquals(d(2024, 7, 15), p.get(0).accrualEnd());
    }

    @Test
    void monthEndDoesNotDrift() {
        List<CouponPeriod> p = ScheduleGenerator.generate(d(2024, 8, 31), d(2026, 8, 31),
                Frequency.SEMI_ANNUAL, BusinessDayConvention.UNADJUSTED, WEEKENDS);
        List<LocalDate> ends = p.stream().map(CouponPeriod::accrualEnd).toList();
        assertEquals(List.of(d(2025, 2, 28), d(2025, 8, 31), d(2026, 2, 28), d(2026, 8, 31)), ends);
    }

    @Test
    void accrualDatesStayUnadjustedWhilePaymentDateMoves() {
        // 2024-08-31 is a Saturday
        List<CouponPeriod> mf = ScheduleGenerator.generate(d(2024, 2, 29), d(2024, 8, 31),
                Frequency.SEMI_ANNUAL, BusinessDayConvention.MODIFIED_FOLLOWING, WEEKENDS);
        List<CouponPeriod> fol = ScheduleGenerator.generate(d(2024, 2, 29), d(2024, 8, 31),
                Frequency.SEMI_ANNUAL, BusinessDayConvention.FOLLOWING, WEEKENDS);
        assertEquals(1, mf.size());
        assertEquals(d(2024, 8, 31), mf.get(0).accrualEnd());
        assertEquals(d(2024, 8, 30), mf.get(0).paymentDate());
        assertEquals(d(2024, 8, 31), fol.get(0).accrualEnd());
        assertEquals(d(2024, 9, 2), fol.get(0).paymentDate());
    }

    @Test
    void invalidInputsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> ScheduleGenerator.generate(
                d(2025, 1, 1), d(2025, 1, 1), Frequency.ANNUAL, BusinessDayConvention.FOLLOWING, WEEKENDS));
        assertThrows(IllegalArgumentException.class, () -> ScheduleGenerator.generate(
                d(2025, 1, 2), d(2025, 1, 1), Frequency.ANNUAL, BusinessDayConvention.FOLLOWING, WEEKENDS));
        assertThrows(NullPointerException.class, () -> ScheduleGenerator.generate(
                null, d(2025, 1, 1), Frequency.ANNUAL, BusinessDayConvention.FOLLOWING, WEEKENDS));
    }

    @Test
    void returnedScheduleIsImmutable() {
        List<CouponPeriod> p = ScheduleGenerator.generate(d(2024, 1, 15), d(2025, 1, 15),
                Frequency.ANNUAL, BusinessDayConvention.FOLLOWING, WEEKENDS);
        assertThrows(UnsupportedOperationException.class, () -> p.add(p.get(0)));
    }

    @Test
    void structuralInvariantsHoldForRandomBonds() {
        Random rnd = new Random(2024); // fixed seed -> reproducible
        List<LocalDate> hol = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            hol.add(d(2000, 1, 1).plusDays(rnd.nextInt(16000)));
        }
        HolidayCalendar cal = HolidayCalendar.withHolidays(hol);
        Frequency[] freqs = Frequency.values();
        BusinessDayConvention[] convs = BusinessDayConvention.values();

        for (int i = 0; i < 1500; i++) {
            LocalDate issue = d(2000, 1, 1).plusDays(rnd.nextInt(8000));
            LocalDate maturity = issue.plusDays(1 + rnd.nextInt(365 * 30));
            Frequency f = freqs[rnd.nextInt(freqs.length)];
            BusinessDayConvention c = convs[rnd.nextInt(convs.length)];
            String ctx = issue + " -> " + maturity + " " + f + " " + c;

            List<CouponPeriod> p = ScheduleGenerator.generate(issue, maturity, f, c, cal);

            assertEquals(issue, p.get(0).accrualStart(), ctx);
            assertEquals(maturity, p.get(p.size() - 1).accrualEnd(), ctx);
            for (int k = 0; k < p.size(); k++) {
                if (k > 0) {
                    assertEquals(p.get(k - 1).accrualEnd(), p.get(k).accrualStart(), "contiguous " + ctx);
                }
                LocalDate pay = p.get(k).paymentDate();
                LocalDate end = p.get(k).accrualEnd();
                if (c != BusinessDayConvention.UNADJUSTED) {
                    assertTrue(cal.isBusinessDay(pay), "payment is a business day " + ctx);
                }
                if (c == BusinessDayConvention.FOLLOWING) {
                    assertFalse(pay.isBefore(end), "following never moves earlier " + ctx);
                }
                if (c == BusinessDayConvention.PRECEDING) {
                    assertFalse(pay.isAfter(end), "preceding never moves later " + ctx);
                }
            }
        }
    }
}