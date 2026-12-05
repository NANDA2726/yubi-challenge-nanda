package com.nanda.bond.schedule;

import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;

public final class ScheduleGenerator {

    private ScheduleGenerator() {
    }

    /**
     * Builds the coupon schedule backward from maturity. Every date is computed from the maturity anchor
     * (not from the previous date), so month-end clamping never causes drift. If issue is not on a coupon
     * date, the first period is a short stub starting at issue.
     */
    public static List<CouponPeriod> generate(LocalDate issue, LocalDate maturity, Frequency frequency,
                                              BusinessDayConvention convention, HolidayCalendar calendar) {
        Objects.requireNonNull(issue, "issue must not be null");
        Objects.requireNonNull(maturity, "maturity must not be null");
        Objects.requireNonNull(frequency, "frequency must not be null");
        Objects.requireNonNull(convention, "convention must not be null");
        Objects.requireNonNull(calendar, "calendar must not be null");
        if (!maturity.isAfter(issue)) {
            throw new IllegalArgumentException("maturity " + maturity + " must be after issue " + issue);
        }

        int step = frequency.months();
        Deque<LocalDate> dates = new ArrayDeque<>();
        dates.addFirst(maturity);
        for (int k = 1; ; k++) {
            LocalDate d = maturity.minusMonths((long) k * step);
            if (d.isAfter(issue)) {
                dates.addFirst(d);
            } else {
                dates.addFirst(issue); // either d == issue, or a short first stub starts at issue
                break;
            }
        }

        List<LocalDate> list = new ArrayList<>(dates);
        List<CouponPeriod> periods = new ArrayList<>(list.size() - 1);
        for (int i = 0; i < list.size() - 1; i++) {
            LocalDate end = list.get(i + 1);
            periods.add(new CouponPeriod(list.get(i), end, convention.adjust(end, calendar)));
        }
        return List.copyOf(periods);
    }
}