package com.nanda.bond.pricing;

import com.nanda.bond.daycount.DayCountConvention;
import com.nanda.bond.schedule.BusinessDayConvention;
import com.nanda.bond.schedule.Frequency;
import com.nanda.bond.schedule.HolidayCalendar;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class BondPricerTest {

    private static final BigDecimal FIVE_PERCENT = new BigDecimal("0.05");

    private static LocalDate d(int y, int m, int day) {
        return LocalDate.of(y, m, day);
    }

    private static void assertNumber(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual),
                "expected " + expected + " but was " + actual);
    }

    private static Bond fiveYearSixPercent() {
        return Bond.fixedRate(d(2024, 1, 15), d(2029, 1, 15), "0.06",
                Frequency.SEMI_ANNUAL, DayCountConvention.THIRTY_360_BOND_BASIS);
    }

    // ---------- Known values (reference numbers computed independently with 40-digit decimal arithmetic) ----------

    @Test
    void fiveYearSemiAnnualBondAtFivePercent() {
        Quote q = BondPricer.priceFromYield(fiveYearSixPercent(), d(2024, 1, 15), FIVE_PERCENT);
        assertNumber("104.37603197", q.dirtyPrice());
        assertNumber("104.37603197", q.cleanPrice());
        assertNumber("0", q.accruedInterest());
    }

    @Test
    void zeroCouponBond() {
        Bond b = Bond.zeroCoupon(d(2024, 1, 15), d(2029, 1, 15), Frequency.ANNUAL,
                DayCountConvention.THIRTY_360_BOND_BASIS);
        assertNumber("78.35261665", BondPricer.priceFromYield(b, d(2024, 1, 15), FIVE_PERCENT).cleanPrice());
    }

    @Test
    void shortFirstCouponStubIsPricedByFractionOfAPeriod() {
        // Issue 15 Oct 2024 is half a period before the 15 Jan 2025 coupon, so the stub coupon is 1.5
        // and the cash flows sit at 0.5, 1.5 and 2.5 coupon periods.
        Bond coupon = Bond.fixedRate(d(2024, 10, 15), d(2026, 1, 15), "0.06",
                Frequency.SEMI_ANNUAL, DayCountConvention.THIRTY_360_BOND_BASIS);
        assertNumber("101.20644100", BondPricer.priceFromYield(coupon, d(2024, 10, 15), FIVE_PERCENT).dirtyPrice());

        Bond zero = Bond.zeroCoupon(d(2024, 10, 15), d(2026, 1, 15), Frequency.SEMI_ANNUAL,
                DayCountConvention.THIRTY_360_BOND_BASIS);
        assertNumber("94.01352496", BondPricer.priceFromYield(zero, d(2024, 10, 15), FIVE_PERCENT).dirtyPrice());
    }

    @Test
    void accruedInterestMidPeriod() {
        // 15 Apr 2024 is 90 of 180 days into the first 30/360 period, so accrued = half of the 3.00 coupon.
        Quote q = BondPricer.priceFromYield(fiveYearSixPercent(), d(2024, 4, 15), FIVE_PERCENT);
        assertNumber("1.5", q.accruedInterest());
        assertNumber("105.67267835", q.dirtyPrice());
        assertNumber("104.17267835", q.cleanPrice());
    }

    @Test
    void durationAndConvexityKnownValues() {
        Bond zero = Bond.zeroCoupon(d(2024, 1, 15), d(2029, 1, 15), Frequency.ANNUAL,
                DayCountConvention.THIRTY_360_BOND_BASIS);
        Risk rz = BondPricer.risk(zero, d(2024, 1, 15), FIVE_PERCENT);
        assertNumber("5", rz.macaulayDuration());        // a zero-coupon bond's duration is its maturity
        assertNumber("4.76190476", rz.modifiedDuration());
        assertNumber("27.21088435", rz.convexity());

        Risk rc = BondPricer.risk(fiveYearSixPercent(), d(2024, 1, 15), FIVE_PERCENT);
        assertNumber("4.40840759", rc.macaulayDuration());
        assertNumber("4.30088545", rc.modifiedDuration());
        assertNumber("22.07904326", rc.convexity());
    }

    @Test
    void yieldFromPriceRecoversKnownYield() {
        assertNumber("0.0500000000", BondPricer.yieldFromCleanPrice(
                fiveYearSixPercent(), d(2024, 1, 15), new BigDecimal("104.37603197")));
    }

    // ---------- Invariants ----------

    @Test
    void parBond_couponEqualsYield_pricesAtPar_forEveryDayCount() {
        for (DayCountConvention dc : DayCountConvention.values()) {
            Bond par = Bond.fixedRate(d(2024, 1, 15), d(2034, 1, 15), "0.07", Frequency.SEMI_ANNUAL, dc);
            for (LocalDate settle : new LocalDate[]{d(2024, 1, 15), d(2026, 7, 15), d(2031, 1, 15)}) {
                BigDecimal clean = BondPricer.priceFromYield(par, settle, new BigDecimal("0.07")).cleanPrice();
                assertEquals(100.0, clean.doubleValue(), 1e-8, dc.label() + " " + settle);
            }
        }
    }

    @Test
    void dirtyEqualsCleanPlusAccrued_priceFallsAsYieldRises_andRoundTripsThroughSolver() {
        Random rnd = new Random(99); // fixed seed -> reproducible
        Frequency[] freqs = Frequency.values();
        DayCountConvention[] counts = DayCountConvention.values();
        BusinessDayConvention[] adjustments = BusinessDayConvention.values();

        for (int i = 0; i < 3000; i++) {
            LocalDate issue = d(2010, 1, 1).plusDays(rnd.nextInt(5000));
            int life = 400 + rnd.nextInt(9000);
            LocalDate maturity = issue.plusDays(life);
            LocalDate settle = issue.plusDays(rnd.nextInt(life - 366));
            Bond bond = new Bond(issue, maturity, BigDecimal.valueOf(rnd.nextInt(1501), 4),
                    freqs[rnd.nextInt(4)], counts[rnd.nextInt(5)], adjustments[rnd.nextInt(4)],
                    HolidayCalendar.weekendsOnly());
            BigDecimal yield = BigDecimal.valueOf(50 + rnd.nextInt(1950), 4);
            String ctx = bond + " settle " + settle + " yield " + yield;

            Quote q = BondPricer.priceFromYield(bond, settle, yield);
            assertEquals(0, q.dirtyPrice().compareTo(q.cleanPrice().add(q.accruedInterest())), "dirty = clean + accrued " + ctx);
            assertTrue(q.accruedInterest().signum() >= 0, "accrued is never negative " + ctx);

            Quote higherYield = BondPricer.priceFromYield(bond, settle, yield.add(new BigDecimal("0.001")));
            assertTrue(higherYield.dirtyPrice().compareTo(q.dirtyPrice()) < 0, "price falls as yield rises " + ctx);

            BigDecimal recovered = BondPricer.yieldFromCleanPrice(bond, settle, q.cleanPrice());
            assertEquals(yield.doubleValue(), recovered.doubleValue(), 1e-8, "round trip " + ctx);
        }
    }

    @Test
    void deterministic_evenWhenPricedConcurrentlyOnManyThreads() {
        Bond bond = fiveYearSixPercent();
        Set<Quote> distinct = IntStream.range(0, 4000).parallel()
                .mapToObj(i -> BondPricer.priceFromYield(bond, d(2025, 5, 5), new BigDecimal("0.0731")))
                .collect(Collectors.toSet());
        assertEquals(1, distinct.size());
    }

    // ---------- Rejected inputs ----------

    @Test
    void settlementOutsideBondLifeIsRejected() {
        Bond bond = fiveYearSixPercent();
        assertThrows(IllegalArgumentException.class,
                () -> BondPricer.priceFromYield(bond, d(2029, 1, 15), FIVE_PERCENT));   // at maturity
        assertThrows(IllegalArgumentException.class,
                () -> BondPricer.priceFromYield(bond, d(2023, 12, 31), FIVE_PERCENT));  // before issue
    }

    @Test
    void invalidYieldAndPriceAreRejected() {
        Bond bond = fiveYearSixPercent();
        LocalDate settle = d(2024, 1, 15);
        assertThrows(IllegalArgumentException.class,
                () -> BondPricer.priceFromYield(bond, settle, new BigDecimal("-2")));
        assertThrows(IllegalArgumentException.class,
                () -> BondPricer.risk(bond, settle, new BigDecimal("-1")));
        assertThrows(IllegalArgumentException.class,
                () -> BondPricer.yieldFromCleanPrice(bond, settle, BigDecimal.ZERO));
        assertThrows(IllegalArgumentException.class,
                () -> BondPricer.yieldFromCleanPrice(bond, settle, new BigDecimal("-5")));
        assertThrows(IllegalArgumentException.class,
                () -> BondPricer.yieldFromCleanPrice(bond, settle, new BigDecimal("1e30")));
        assertThrows(NullPointerException.class,
                () -> BondPricer.priceFromYield(bond, settle, null));
    }

    @Test
    void invalidTermSheetsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> Bond.fixedRate(d(2025, 1, 1), d(2024, 1, 1), "0.06",
                Frequency.ANNUAL, DayCountConvention.ACT_365F));
        assertThrows(IllegalArgumentException.class, () -> Bond.fixedRate(d(2024, 1, 1), d(2029, 1, 1), "6",
                Frequency.ANNUAL, DayCountConvention.ACT_365F));  // 6 would mean 600%, almost certainly "6%" typed wrong
        assertThrows(IllegalArgumentException.class, () -> Bond.fixedRate(d(2024, 1, 1), d(2029, 1, 1), "-0.01",
                Frequency.ANNUAL, DayCountConvention.ACT_365F));
    }
}