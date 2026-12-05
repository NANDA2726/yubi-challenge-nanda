package com.nanda.bond.pricing;

import com.nanda.bond.daycount.DayCountConvention;
import com.nanda.bond.schedule.CouponPeriod;
import com.nanda.bond.schedule.ScheduleGenerator;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

/**
 * Immutable snapshot of a bond's outstanding cash flows as seen from one settlement date.
 * Cash-flow amounts and accrued interest are exact BigDecimal values (per 100 nominal);
 * discounting uses StrictMath.pow, which is bit-for-bit reproducible on every JVM and platform.
 */
public final class CashFlowModel {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    static final int MONEY_SCALE = 8;

    private final double[] amounts;
    private final double[] tau;
    private final BigDecimal accrued;
    private final int perYear;

    private CashFlowModel(double[] amounts, double[] tau, BigDecimal accrued, int perYear) {
        this.amounts = amounts;
        this.tau = tau;
        this.accrued = accrued;
        this.perYear = perYear;
    }

    public static CashFlowModel build(Bond bond, LocalDate settlement) {
        if (settlement == null) {
            throw new NullPointerException("settlement must not be null");
        }
        if (settlement.isBefore(bond.issue()) || !settlement.isBefore(bond.maturity())) {
            throw new IllegalArgumentException("settlement " + settlement + " must be on/after issue "
                    + bond.issue() + " and before maturity " + bond.maturity());
        }

        List<CouponPeriod> periods = ScheduleGenerator.generate(bond.issue(), bond.maturity(),
                bond.frequency(), bond.businessDay(), bond.calendar());
        int n = periods.size();
        int perYear = bond.frequency().perYear();
        DayCountConvention dc = bond.dayCount();
        LocalDate notionalFirstStart = bond.maturity().minusMonths((long) n * bond.frequency().months());

        int cur = 0;
        while (!periods.get(cur).accrualEnd().isAfter(settlement)) {
            cur++;
        }

        BigDecimal regularCoupon = HUNDRED.multiply(bond.couponRate())
                .divide(BigDecimal.valueOf(perYear), 16, RoundingMode.HALF_EVEN);

        int m = n - cur;
        double[] amounts = new double[m];
        double[] tau = new double[m];
        BigDecimal accrued = BigDecimal.ZERO;
        double tau0 = 0;

        for (int j = 0; j < m; j++) {
            int idx = cur + j;
            CouponPeriod p = periods.get(idx);
            BigDecimal r = regularFraction(p, idx, notionalFirstStart, dc);
            BigDecimal coupon = regularCoupon.multiply(r);
            double amount = coupon.doubleValue();
            if (idx == n - 1) {
                amount += 100.0;
            }
            amounts[j] = amount;

            if (j == 0) {
                BigDecimal a = dc.yearFraction(p.accrualStart(), settlement)
                        .divide(dc.yearFraction(p.accrualStart(), p.accrualEnd()), 16, RoundingMode.HALF_EVEN);
                accrued = coupon.multiply(a).setScale(MONEY_SCALE, RoundingMode.HALF_EVEN);
                tau0 = BigDecimal.ONE.subtract(a).multiply(r).doubleValue();
            }
            tau[j] = tau0 + j;
        }
        return new CashFlowModel(amounts, tau, accrued, perYear);
    }

    /** 1 for a regular period; for a short first stub, its length as a fraction of a regular period. */
    private static BigDecimal regularFraction(CouponPeriod p, int index, LocalDate notionalFirstStart,
                                              DayCountConvention dc) {
        if (index > 0 || p.accrualStart().equals(notionalFirstStart)) {
            return BigDecimal.ONE;
        }
        BigDecimal stub = dc.yearFraction(p.accrualStart(), p.accrualEnd());
        BigDecimal full = dc.yearFraction(notionalFirstStart, p.accrualEnd());
        return stub.divide(full, 16, RoundingMode.HALF_EVEN);
    }

    public BigDecimal accruedInterest() {
        return accrued;
    }

    public int perYear() {
        return perYear;
    }

    public int cashFlowCount() {
        return amounts.length;
    }

    /** Dirty price per 100 at periodically compounded yield y (decimal). Requires 1 + y/perYear > 0. */
    public double dirtyPrice(double y) {
        double base = base(y);
        double sum = 0;
        for (int i = 0; i < amounts.length; i++) {
            sum += amounts[i] * StrictMath.pow(base, -tau[i]);
        }
        return sum;
    }

    /** dP/dy. Always negative for positive cash flows. */
    public double dirtyPriceDerivative(double y) {
        double base = base(y);
        double sum = 0;
        for (int i = 0; i < amounts.length; i++) {
            sum += amounts[i] * tau[i] * StrictMath.pow(base, -tau[i] - 1.0);
        }
        return -sum / perYear;
    }

    /** Dirty price and its slope dP/dy, returned together by {@link #priceAndSlope(double)}. */
    record PriceAndSlope(double price, double slope) {
    }

    /**
     * Price and dP/dy in a single pass with one StrictMath.pow per cash flow. Each term of the
     * derivative is the price term times tau / (perYear * base), so the second pow that
     * dirtyPriceDerivative performs is not needed. Used by the yield solver.
     */
    PriceAndSlope priceAndSlope(double y) {
        double base = base(y);
        double sum = 0;
        double weighted = 0;
        for (int i = 0; i < amounts.length; i++) {
            double pv = amounts[i] * StrictMath.pow(base, -tau[i]);
            sum += pv;
            weighted += tau[i] * pv;
        }
        return new PriceAndSlope(sum, -weighted / (perYear * base));
    }

    /** Macaulay duration in years. */
    public double macaulayDuration(double y) {
        double base = base(y);
        double weighted = 0;
        double total = 0;
        for (int i = 0; i < amounts.length; i++) {
            double pv = amounts[i] * StrictMath.pow(base, -tau[i]);
            weighted += (tau[i] / perYear) * pv;
            total += pv;
        }
        return weighted / total;
    }

    /** Convexity in years squared. */
    public double convexity(double y) {
        double base = base(y);
        double sum = 0;
        double total = 0;
        for (int i = 0; i < amounts.length; i++) {
            sum += amounts[i] * tau[i] * (tau[i] + 1.0) * StrictMath.pow(base, -tau[i] - 2.0);
            total += amounts[i] * StrictMath.pow(base, -tau[i]);
        }
        return sum / ((double) perYear * perYear) / total;
    }

    private double base(double y) {
        double base = 1.0 + y / perYear;
        if (!(base > 0.0)) {
            throw new IllegalArgumentException("yield " + y + " is not valid for compounding "
                    + perYear + "x per year (needs yield > -" + perYear + ")");
        }
        return base;
    }
}