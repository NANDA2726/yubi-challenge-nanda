package com.nanda.bond.pricing;

import com.nanda.bond.daycount.DayCountConvention;
import com.nanda.bond.schedule.BusinessDayConvention;
import com.nanda.bond.schedule.Frequency;
import com.nanda.bond.schedule.HolidayCalendar;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Term sheet of a fixed-rate (or zero-coupon) bullet bond, priced per 100 of nominal.
 * couponRate is an annual rate as a decimal (0.06 = 6%); zero means a zero-coupon bond.
 * frequency also fixes the yield compounding convention.
 */
public record Bond(LocalDate issue,
                   LocalDate maturity,
                   BigDecimal couponRate,
                   Frequency frequency,
                   DayCountConvention dayCount,
                   BusinessDayConvention businessDay,
                   HolidayCalendar calendar) {

    public Bond {
        Objects.requireNonNull(issue, "issue must not be null");
        Objects.requireNonNull(maturity, "maturity must not be null");
        Objects.requireNonNull(couponRate, "couponRate must not be null");
        Objects.requireNonNull(frequency, "frequency must not be null");
        Objects.requireNonNull(dayCount, "dayCount must not be null");
        Objects.requireNonNull(businessDay, "businessDay must not be null");
        Objects.requireNonNull(calendar, "calendar must not be null");
        if (!maturity.isAfter(issue)) {
            throw new IllegalArgumentException("maturity " + maturity + " must be after issue " + issue);
        }
        if (couponRate.signum() < 0 || couponRate.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("couponRate must be between 0 and 1 (e.g. 0.06 for 6%), got " + couponRate);
        }
    }

    /** Fixed-rate bond with Modified Following payment dates on a weekends-only calendar. */
    public static Bond fixedRate(LocalDate issue, LocalDate maturity, String couponRate,
                                 Frequency frequency, DayCountConvention dayCount) {
        return new Bond(issue, maturity, new BigDecimal(couponRate), frequency, dayCount,
                BusinessDayConvention.MODIFIED_FOLLOWING, HolidayCalendar.weekendsOnly());
    }

    public static Bond zeroCoupon(LocalDate issue, LocalDate maturity,
                                  Frequency compounding, DayCountConvention dayCount) {
        return fixedRate(issue, maturity, "0", compounding, dayCount);
    }
}