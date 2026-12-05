package com.nanda.bond.daycount;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * Day-count conventions. dayCount() is an exact integer; yearFraction() is a
 * BigDecimal rounded once to 12 decimal places (HALF_EVEN).
 */
public enum DayCountConvention {

    /** 30/360 Bond Basis (ISDA): D1=31 -> 30; D2=31 -> 30 only if D1 is 30 after adjustment. */
    THIRTY_360_BOND_BASIS("30/360") {
        @Override
        public long dayCount(LocalDate start, LocalDate end) {
            validate(start, end);
            int d1 = start.getDayOfMonth();
            int d2 = end.getDayOfMonth();
            if (d1 == 31) d1 = 30;
            if (d2 == 31 && d1 == 30) d2 = 30;
            return thirty360(start, end, d1, d2);
        }

        @Override
        public BigDecimal yearFraction(LocalDate start, LocalDate end) {
            return fin(ratio(dayCount(start, end), 360));
        }
    },

    /** 30E/360 (Eurobond): D1=31 -> 30 and D2=31 -> 30, always. */
    THIRTY_E_360("30E/360") {
        @Override
        public long dayCount(LocalDate start, LocalDate end) {
            validate(start, end);
            int d1 = Math.min(start.getDayOfMonth(), 30);
            int d2 = Math.min(end.getDayOfMonth(), 30);
            return thirty360(start, end, d1, d2);
        }

        @Override
        public BigDecimal yearFraction(LocalDate start, LocalDate end) {
            return fin(ratio(dayCount(start, end), 360));
        }
    },

    /** ACT/360: actual days / 360. */
    ACT_360("ACT/360") {
        @Override
        public long dayCount(LocalDate start, LocalDate end) {
            validate(start, end);
            return ChronoUnit.DAYS.between(start, end);
        }

        @Override
        public BigDecimal yearFraction(LocalDate start, LocalDate end) {
            return fin(ratio(dayCount(start, end), 360));
        }
    },

    /** ACT/365 Fixed: actual days / 365, even in leap years. */
    ACT_365F("ACT/365F") {
        @Override
        public long dayCount(LocalDate start, LocalDate end) {
            validate(start, end);
            return ChronoUnit.DAYS.between(start, end);
        }

        @Override
        public BigDecimal yearFraction(LocalDate start, LocalDate end) {
            return fin(ratio(dayCount(start, end), 365));
        }
    },

    /** ACT/ACT (ISDA): each calendar year's days are divided by that year's length. */
    ACT_ACT_ISDA("ACT/ACT ISDA") {
        @Override
        public long dayCount(LocalDate start, LocalDate end) {
            validate(start, end);
            return ChronoUnit.DAYS.between(start, end);
        }

        @Override
        public BigDecimal yearFraction(LocalDate start, LocalDate end) {
            validate(start, end);
            int y1 = start.getYear();
            int y2 = end.getYear();
            if (y1 == y2) {
                return fin(ratio(ChronoUnit.DAYS.between(start, end), start.lengthOfYear()));
            }
            LocalDate nextYearStart = LocalDate.of(y1 + 1, 1, 1);
            LocalDate endYearStart = LocalDate.of(y2, 1, 1);
            BigDecimal first = ratio(ChronoUnit.DAYS.between(start, nextYearStart), start.lengthOfYear());
            BigDecimal last = ratio(ChronoUnit.DAYS.between(endYearStart, end), end.lengthOfYear());
            BigDecimal wholeYears = BigDecimal.valueOf(y2 - y1 - 1L);
            return fin(first.add(wholeYears).add(last));
        }
    };

    private final String label;

    DayCountConvention(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public abstract long dayCount(LocalDate start, LocalDate end);

    public abstract BigDecimal yearFraction(LocalDate start, LocalDate end);

    // ---- shared helpers (package-private so the constant bodies can use them) ----

    static void validate(LocalDate start, LocalDate end) {
        Objects.requireNonNull(start, "start date must not be null");
        Objects.requireNonNull(end, "end date must not be null");
        if (end.isBefore(start)) {
            throw new IllegalArgumentException("end date " + end + " is before start date " + start);
        }
    }

    static long thirty360(LocalDate start, LocalDate end, int d1, int d2) {
        return 360L * (end.getYear() - start.getYear())
                + 30L * (end.getMonthValue() - start.getMonthValue())
                + (d2 - d1);
    }

    /** Division at 16 decimals so that the single final rounding to 12 is the only visible one. */
    static BigDecimal ratio(long numerator, long denominator) {
        return BigDecimal.valueOf(numerator)
                .divide(BigDecimal.valueOf(denominator), 16, RoundingMode.HALF_EVEN);
    }

    static BigDecimal fin(BigDecimal value) {
        return value.setScale(12, RoundingMode.HALF_EVEN);
    }
}