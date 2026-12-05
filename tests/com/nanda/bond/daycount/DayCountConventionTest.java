package com.nanda.bond.daycount;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Random;

import static com.nanda.bond.daycount.DayCountConvention.*;
import static org.junit.jupiter.api.Assertions.*;

class DayCountConventionTest {

    private static LocalDate d(int y, int m, int day) {
        return LocalDate.of(y, m, day);
    }

    private static void assertYf(double expected, BigDecimal actual) {
        assertEquals(expected, actual.doubleValue(), 1e-11);
    }

    // ---------- 30/360 Bond Basis ----------

    @Test
    void bondBasis_endOfMonth31stTo31st() {
        assertEquals(60, THIRTY_360_BOND_BASIS.dayCount(d(2024, 1, 31), d(2024, 3, 31)));
    }

    @Test
    void bondBasis_d2StaysThirtyOneWhenD1BelowThirty() {
        // D1 = 29, D2 = 31 stays 31 under Bond Basis: 30*2 + (31-29) = 62
        assertEquals(62, THIRTY_360_BOND_BASIS.dayCount(d(2024, 1, 29), d(2024, 3, 31)));
    }

    @Test
    void bondBasis_leapFebruary() {
        assertEquals(29, THIRTY_360_BOND_BASIS.dayCount(d(2024, 1, 30), d(2024, 2, 29)));
    }

    @Test
    void bondBasis_fullYearIsExactlyOne() {
        assertEquals(0, BigDecimal.ONE.compareTo(
                THIRTY_360_BOND_BASIS.yearFraction(d(2024, 1, 1), d(2025, 1, 1))));
    }

    // ---------- 30E/360 ----------

    @Test
    void thirtyE_alwaysCapsD2AtThirty() {
        // Same dates as the Bond Basis case above, but 30E gives 61, not 62.
        assertEquals(61, THIRTY_E_360.dayCount(d(2024, 1, 29), d(2024, 3, 31)));
    }

    // ---------- ACT conventions ----------

    @Test
    void act360_halfYear2024() {
        assertEquals(182, ACT_360.dayCount(d(2024, 1, 1), d(2024, 7, 1)));
        assertYf(182.0 / 360.0, ACT_360.yearFraction(d(2024, 1, 1), d(2024, 7, 1)));
    }

    @Test
    void act365F_ignoresLeapYear() {
        // 366 actual days in 2024 -> 366/365 > 1 under ACT/365F
        assertYf(366.0 / 365.0, ACT_365F.yearFraction(d(2024, 1, 1), d(2025, 1, 1)));
    }

    // ---------- ACT/ACT ISDA ----------

    @Test
    void actActIsda_fullLeapYearIsOne() {
        assertYf(1.0, ACT_ACT_ISDA.yearFraction(d(2024, 1, 1), d(2025, 1, 1)));
    }

    @Test
    void actActIsda_spansTwoYearsWithDifferentLengths() {
        // 184/365 (2023 part) + 182/366 (2024 part)
        assertYf(184.0 / 365.0 + 182.0 / 366.0,
                ACT_ACT_ISDA.yearFraction(d(2023, 7, 1), d(2024, 7, 1)));
    }

    @Test
    void actActIsda_multipleWholeYearsInBetween() {
        assertYf(5.0, ACT_ACT_ISDA.yearFraction(d(2020, 1, 1), d(2025, 1, 1)));
    }

    // ---------- Invariants across ALL conventions ----------

    @Test
    void sameDateGivesZero() {
        for (DayCountConvention c : values()) {
            assertEquals(0, c.dayCount(d(2024, 2, 29), d(2024, 2, 29)), c.label());
            assertEquals(0, BigDecimal.ZERO.compareTo(
                    c.yearFraction(d(2024, 2, 29), d(2024, 2, 29))), c.label());
        }
    }

    @Test
    void endBeforeStartIsRejected() {
        for (DayCountConvention c : values()) {
            assertThrows(IllegalArgumentException.class,
                    () -> c.yearFraction(d(2024, 6, 1), d(2024, 5, 31)), c.label());
        }
    }

    @Test
    void nullDatesAreRejected() {
        for (DayCountConvention c : values()) {
            assertThrows(NullPointerException.class,
                    () -> c.dayCount(null, d(2024, 1, 1)), c.label());
        }
    }

    @Test
    void deterministic_sameInputSameOutput() {
        for (DayCountConvention c : values()) {
            BigDecimal a = c.yearFraction(d(2023, 3, 15), d(2027, 9, 30));
            BigDecimal b = c.yearFraction(d(2023, 3, 15), d(2027, 9, 30));
            assertEquals(a, b, c.label()); // equals(), so scale must match too
        }
    }

    @Test
    void additivity_actConventions() {
        // yf(a,c) = yf(a,b) + yf(b,c) must hold for the ACT-based conventions
        // (up to the 12-decimal rounding on each of the three values).
        Random rnd = new Random(42); // fixed seed -> reproducible
        DayCountConvention[] actBased = {ACT_360, ACT_365F, ACT_ACT_ISDA};
        for (int i = 0; i < 2000; i++) {
            LocalDate a = d(2000, 1, 1).plusDays(rnd.nextInt(9000));
            LocalDate b = a.plusDays(rnd.nextInt(3000));
            LocalDate c = b.plusDays(rnd.nextInt(3000));
            for (DayCountConvention conv : actBased) {
                BigDecimal whole = conv.yearFraction(a, c);
                BigDecimal parts = conv.yearFraction(a, b).add(conv.yearFraction(b, c));
                assertEquals(whole.doubleValue(), parts.doubleValue(), 2e-12,
                        conv.label() + " " + a + " " + b + " " + c);
            }
        }
    }

    @Test
    void yearFractionIsMonotonic() {
        Random rnd = new Random(7);
        for (int i = 0; i < 2000; i++) {
            LocalDate a = d(2000, 1, 1).plusDays(rnd.nextInt(9000));
            LocalDate b = a.plusDays(rnd.nextInt(2000));
            LocalDate c = b.plusDays(rnd.nextInt(2000));
            for (DayCountConvention conv : values()) {
                assertTrue(conv.yearFraction(a, b).compareTo(conv.yearFraction(a, c)) <= 0,
                        conv.label() + " " + a + " " + b + " " + c);
            }
        }
    }
}