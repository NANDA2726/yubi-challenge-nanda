package com.nanda.bond.schedule;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

public final class ScheduleGenerator {

    private ScheduleGenerator() {
    }

    /**
     * Accrual dates, ascending, from issue to maturity. Built backward from maturity with every date computed
     * from the maturity anchor (never from the previous date), so month-end clamping cannot cause drift.
     * If issue is not on a coupon date, the first period is a short stub starting at issue.
     */
    public static List<LocalDate> accrualDates(LocalDate issue, LocalDate maturity, Frequency frequency) {
        Objects.requireNonNull(issue, "issue must not be null");
        Objects.requireNonNull(maturity, "maturity must not be null");
        Objects.requireNonNull(frequency, "frequency must not be null");
        if (!maturity.isAfter(issue)) {
            throw new IllegalArgumentException("maturity " + maturity + " must be after issue " + issue);
        }

        int step = frequency.months();
        List<LocalDate> descending = new ArrayList<>();
        descending.add(maturity);
        for (int k = 1; ; k++) {
            LocalDate d = maturity.minusMonths((long) k * step);
            if (d.isAfter(issue)) {
                descending.add(d);
            } else {
                descending.add(issue);
                break;
            }
        }
        Collections.reverse(descending);
        return Collections.unmodifiableList(descending);
    }

    /** Coupon periods with business-day-adjusted payment dates; accrual dates come from accrualDates(). */
    public static List<CouponPeriod> generate(LocalDate issue, LocalDate maturity, Frequency frequency,
                                              BusinessDayConvention convention, HolidayCalendar calendar) {
        Objects.requireNonNull(issue, "issue must not be null");
        Objects.requireNonNull(maturity, "maturity must not be null");
        Objects.requireNonNull(frequency, "frequency must not be null");
        Objects.requireNonNull(convention, "convention must not be null");
        Objects.requireNonNull(calendar, "calendar must not be null");

        List<LocalDate> dates = accrualDates(issue, maturity, frequency);
        List<CouponPeriod> periods = new ArrayList<>(dates.size() - 1);
        for (int i = 0; i < dates.size() - 1; i++) {
            LocalDate end = dates.get(i + 1);
            periods.add(new CouponPeriod(dates.get(i), end, convention.adjust(end, calendar)));
        }
        return List.copyOf(periods);
    }
}