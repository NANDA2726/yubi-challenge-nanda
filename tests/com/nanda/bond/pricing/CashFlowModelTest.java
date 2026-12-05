package com.nanda.bond.pricing;

import com.nanda.bond.daycount.DayCountConvention;
import com.nanda.bond.schedule.BusinessDayConvention;
import com.nanda.bond.schedule.CouponPeriod;
import com.nanda.bond.schedule.Frequency;
import com.nanda.bond.schedule.HolidayCalendar;
import com.nanda.bond.schedule.ScheduleGenerator;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class CashFlowModelTest {

    private static LocalDate d(int y, int m, int day) {
        return LocalDate.of(y, m, day);
    }

    private static Bond randomBond(Random rnd) {
        LocalDate issue = d(2010, 1, 1).plusDays(rnd.nextInt(5000));
        LocalDate maturity = issue.plusDays(400 + rnd.nextInt(9000));
        return new Bond(issue, maturity, BigDecimal.valueOf(rnd.nextInt(1501), 4),
                Frequency.values()[rnd.nextInt(4)], DayCountConvention.values()[rnd.nextInt(5)],
                BusinessDayConvention.values()[rnd.nextInt(4)], HolidayCalendar.weekendsOnly());
    }

    private static LocalDate randomSettlement(Random rnd, Bond bond) {
        long life = bond.maturity().toEpochDay() - bond.issue().toEpochDay();
        return bond.issue().plusDays(rnd.nextInt((int) (life - 366)));
    }

    /** Straightforward reference: one StrictMath.pow per cash flow, no shortcuts. */
    private static double naivePrice(CashFlowModel m, double y) {
        double base = 1.0 + y / m.perYear();
        double sum = 0;
        for (int i = 0; i < m.cashFlowCount(); i++) {
            sum += m.cashFlowAmount(i) * StrictMath.pow(base, -m.periodsFromSettlement(i));
        }
        return sum;
    }

    @Test
    void fastPriceMatchesTheNaivePowPerCashFlowFormula() {
        Random rnd = new Random(5);
        for (int i = 0; i < 3000; i++) {
            Bond bond = randomBond(rnd);
            LocalDate settle = randomSettlement(rnd, bond);
            CashFlowModel m = CashFlowModel.build(bond, settle);
            for (double y : new double[]{0.0, 0.005, 0.0731, 0.2, -0.02}) {
                double naive = naivePrice(m, y);
                assertEquals(naive, m.dirtyPrice(y), 1e-11 * Math.max(1.0, Math.abs(naive)),
                        bond + " settle " + settle + " y " + y);
            }
        }
    }

    @Test
    void derivativeMatchesACentralDifference() {
        Random rnd = new Random(6);
        double[] slope = new double[1];
        double h = 1e-6;
        for (int i = 0; i < 500; i++) {
            Bond bond = randomBond(rnd);
            CashFlowModel m = CashFlowModel.build(bond, randomSettlement(rnd, bond));
            double y = 0.01 + rnd.nextInt(1500) / 10000.0;
            m.priceAndDerivative(y, slope);
            double numeric = (m.dirtyPrice(y + h) - m.dirtyPrice(y - h)) / (2 * h);
            assertTrue(slope[0] < 0, "price falls as yield rises");
            assertEquals(numeric, slope[0], 1e-6 * Math.abs(numeric), bond + " y " + y);
        }
    }

    @Test
    void priceAndDerivativeReturnsExactlyTheSamePriceAsDirtyPrice() {
        Random rnd = new Random(7);
        double[] slope = new double[1];
        for (int i = 0; i < 500; i++) {
            Bond bond = randomBond(rnd);
            CashFlowModel m = CashFlowModel.build(bond, randomSettlement(rnd, bond));
            assertEquals(m.dirtyPrice(0.0617), m.priceAndDerivative(0.0617, slope));
        }
    }

    @Test
    void cashFlowCountMatchesTheScheduleGenerator() {
        Random rnd = new Random(8);
        for (int i = 0; i < 1500; i++) {
            Bond bond = randomBond(rnd);
            LocalDate settle = randomSettlement(rnd, bond);
            List<CouponPeriod> periods = ScheduleGenerator.generate(bond.issue(), bond.maturity(),
                    bond.frequency(), bond.businessDay(), bond.calendar());
            long outstanding = periods.stream().filter(p -> p.accrualEnd().isAfter(settle)).count();
            assertEquals(outstanding, CashFlowModel.build(bond, settle).cashFlowCount(), bond + " settle " + settle);
        }
    }

    @Test
    void couponBondAtIssueHasEqualCouponsAndRedemptionInTheLastFlow() {
        Bond bond = Bond.fixedRate(d(2024, 1, 15), d(2029, 1, 15), "0.06",
                Frequency.SEMI_ANNUAL, DayCountConvention.THIRTY_360_BOND_BASIS);
        CashFlowModel m = CashFlowModel.build(bond, d(2024, 1, 15));
        assertEquals(10, m.cashFlowCount());
        assertEquals(3.0, m.cashFlowAmount(0));
        assertEquals(3.0, m.cashFlowAmount(8));
        assertEquals(103.0, m.cashFlowAmount(9));
        assertEquals(1.0, m.periodsFromSettlement(0));
        assertEquals(10.0, m.periodsFromSettlement(9));
    }

    @Test
    void zeroCouponHasOnlyTheRedemptionCashFlow() {
        Bond bond = Bond.zeroCoupon(d(2024, 1, 15), d(2029, 1, 15), Frequency.ANNUAL,
                DayCountConvention.THIRTY_360_BOND_BASIS);
        CashFlowModel m = CashFlowModel.build(bond, d(2024, 1, 15));
        for (int i = 0; i < m.cashFlowCount() - 1; i++) {
            assertEquals(0.0, m.cashFlowAmount(i));
        }
        assertEquals(100.0, m.cashFlowAmount(m.cashFlowCount() - 1));
    }

    @Test
    void periodsFromSettlementRejectsOutOfRangeIndexes() {
        Bond bond = Bond.fixedRate(d(2024, 1, 15), d(2029, 1, 15), "0.06",
                Frequency.SEMI_ANNUAL, DayCountConvention.THIRTY_360_BOND_BASIS);
        CashFlowModel m = CashFlowModel.build(bond, d(2024, 1, 15));
        assertThrows(IndexOutOfBoundsException.class, () -> m.periodsFromSettlement(-1));
        assertThrows(IndexOutOfBoundsException.class, () -> m.periodsFromSettlement(m.cashFlowCount()));
    }

    @Test
    void aPeriodOfZeroLengthUnderThirtyThreeSixtyDoesNotCrash() {
        // 30 Jan to 31 Jan counts as 0 days under 30/360 and 30E/360, so the first (stub) period has zero length.
        // This used to divide by zero.
        for (DayCountConvention dc : new DayCountConvention[]{
                DayCountConvention.THIRTY_360_BOND_BASIS, DayCountConvention.THIRTY_E_360}) {
            Bond bond = Bond.fixedRate(d(2024, 1, 30), d(2024, 7, 31), "0.06", Frequency.MONTHLY, dc);
            CashFlowModel m = CashFlowModel.build(bond, d(2024, 1, 30));
            assertEquals(0, BigDecimal.ZERO.compareTo(m.accruedInterest()), dc.label());
            assertEquals(0.0, m.cashFlowAmount(0), dc.label());          // a zero-length period pays no coupon
            Quote q = BondPricer.priceFromYield(bond, d(2024, 1, 30), new BigDecimal("0.05"));
            assertTrue(q.dirtyPrice().signum() > 0, dc.label());
            assertTrue(Double.isFinite(m.dirtyPrice(0.05)), dc.label());
        }
    }

    @Test
    void monthEndBondsNeverCrashAndAlwaysPriceToAFinitePositiveNumber() {
        Random rnd = new Random(77);
        int[] endish = {28, 29, 30, 31};
        for (int i = 0; i < 6000; i++) {
            LocalDate issue = monthEndish(rnd, endish);
            LocalDate maturity = monthEndish(rnd, endish);
            if (!maturity.isAfter(issue)) {
                continue;
            }
            Bond bond = new Bond(issue, maturity, BigDecimal.valueOf(rnd.nextInt(1501), 4),
                    Frequency.values()[rnd.nextInt(4)], DayCountConvention.values()[rnd.nextInt(5)],
                    BusinessDayConvention.values()[rnd.nextInt(4)], HolidayCalendar.weekendsOnly());
            long life = maturity.toEpochDay() - issue.toEpochDay();
            LocalDate settle = issue.plusDays(rnd.nextInt((int) life));
            String ctx = bond + " settle " + settle;
            Quote q = BondPricer.priceFromYield(bond, settle, BigDecimal.valueOf(50 + rnd.nextInt(1950), 4));
            assertTrue(q.dirtyPrice().signum() > 0, "price is positive " + ctx);
            assertTrue(q.accruedInterest().signum() >= 0, "accrued is not negative " + ctx);
        }
    }

    private static LocalDate monthEndish(Random rnd, int[] days) {
        LocalDate first = LocalDate.of(2015 + rnd.nextInt(8), 1 + rnd.nextInt(12), 1);
        return first.withDayOfMonth(Math.min(days[rnd.nextInt(days.length)], first.lengthOfMonth()));
    }
}