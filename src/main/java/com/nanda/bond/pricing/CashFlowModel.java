package com.nanda.bond.pricing;

import com.nanda.bond.daycount.DayCountConvention;
import com.nanda.bond.schedule.ScheduleGenerator;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

/**
 * Immutable snapshot of a bond's outstanding cash flows as seen from one settlement date.
 * Cash-flow amounts and accrued interest are computed exactly (BigDecimal, per 100 nominal).
 * Outstanding cash flows sit at consecutive times tau0, tau0 + 1, tau0 + 2, ... (in coupon periods), so
 * discounting needs a single StrictMath.pow call (bit-for-bit reproducible on every JVM and platform);
 * every further discount factor is the previous one times 1/(1 + y/f), a plain IEEE multiplication.
 * With at most a few hundred cash flows the accumulated relative error stays below 1e-13, several
 * thousand times smaller than the 8-decimal rounding of every published price.
 */
public final class CashFlowModel {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    static final int MONEY_SCALE = 8;

    private final double[] amounts;
    private final double tau0;
    private final BigDecimal accrued;
    private final int perYear;

    private CashFlowModel(double[] amounts, double tau0, BigDecimal accrued, int perYear) {
        this.amounts = amounts;
        this.tau0 = tau0;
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

        // Pricing discounts at accrual dates, so payment-date adjustment is not needed here.
        List<LocalDate> dates = ScheduleGenerator.accrualDates(bond.issue(), bond.maturity(), bond.frequency());
        int n = dates.size() - 1;
        int perYear = bond.frequency().perYear();
        DayCountConvention dc = bond.dayCount();

        int cur = 0;
        while (!dates.get(cur + 1).isAfter(settlement)) {
            cur++;
        }
        LocalDate start = dates.get(cur);
        LocalDate end = dates.get(cur + 1);

        BigDecimal regularCoupon = HUNDRED.multiply(bond.couponRate())
                .divide(BigDecimal.valueOf(perYear), 16, RoundingMode.HALF_EVEN);

        // Only the very first period of the bond can be a short stub; every later period is regular.
        BigDecimal r = BigDecimal.ONE;
        if (cur == 0) {
            LocalDate notionalFirstStart = bond.maturity().minusMonths((long) n * bond.frequency().months());
            if (!start.equals(notionalFirstStart)) {
                r = dc.yearFraction(start, end)
                        .divide(dc.yearFraction(notionalFirstStart, end), 16, RoundingMode.HALF_EVEN);
            }
        }
        BigDecimal currentCoupon = regularCoupon.multiply(r);
        // Under 30/360 and 30E/360, e.g. 30 Jan to 31 Jan counts as zero days. A period of zero length
        // accrues nothing and (as a stub, r = 0) pays no coupon, so there is nothing to divide by.
        BigDecimal periodLength = dc.yearFraction(start, end);
        BigDecimal elapsed = periodLength.signum() == 0
                ? BigDecimal.ZERO
                : dc.yearFraction(start, settlement).divide(periodLength, 16, RoundingMode.HALF_EVEN);
        BigDecimal accrued = currentCoupon.multiply(elapsed).setScale(MONEY_SCALE, RoundingMode.HALF_EVEN);
        double tau0 = BigDecimal.ONE.subtract(elapsed).multiply(r).doubleValue();

        double[] amounts = new double[n - cur];
        Arrays.fill(amounts, regularCoupon.doubleValue());
        amounts[0] = currentCoupon.doubleValue();
        amounts[amounts.length - 1] += 100.0;
        return new CashFlowModel(amounts, tau0, accrued, perYear);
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

    /** Amount of the i-th outstanding cash flow per 100 nominal (the last one includes the redemption). */
    public double cashFlowAmount(int i) {
        return amounts[i];
    }

    /** Time of the i-th outstanding cash flow from settlement, in coupon periods. */
    public double periodsFromSettlement(int i) {
        if (i < 0 || i >= amounts.length) {
            throw new IndexOutOfBoundsException("cash flow " + i + " of " + amounts.length);
        }
        return tau0 + i;
    }

    /** Dirty price per 100 at periodically compounded yield y (decimal). Requires 1 + y/perYear > 0. */
    public double dirtyPrice(double y) {
        double base = base(y);
        double v = 1.0 / base;
        double discount = StrictMath.pow(base, -tau0);
        double sum = 0;
        for (double amount : amounts) {
            sum += amount * discount;
            discount *= v;
        }
        return sum;
    }

    /**
     * Dirty price, and its derivative dP/dy stored in derivativeOut[0], in one pass: both share every discount
     * factor. The derivative is always negative for positive cash flows.
     */
    public double priceAndDerivative(double y, double[] derivativeOut) {
        double base = base(y);
        double v = 1.0 / base;
        double discount = StrictMath.pow(base, -tau0);
        double sum = 0;
        double weighted = 0;
        for (int i = 0; i < amounts.length; i++) {
            double pv = amounts[i] * discount;
            sum += pv;
            weighted += pv * (tau0 + i);
            discount *= v;
        }
        derivativeOut[0] = -weighted / (perYear * base);
        return sum;
    }

    /** Macaulay duration in years. */
    public double macaulayDuration(double y) {
        double base = base(y);
        double v = 1.0 / base;
        double discount = StrictMath.pow(base, -tau0);
        double weighted = 0;
        double total = 0;
        for (int i = 0; i < amounts.length; i++) {
            double pv = amounts[i] * discount;
            weighted += ((tau0 + i) / perYear) * pv;
            total += pv;
            discount *= v;
        }
        return weighted / total;
    }

    /** Convexity in years squared. */
    public double convexity(double y) {
        double base = base(y);
        double v = 1.0 / base;
        double discount = StrictMath.pow(base, -tau0);
        double sum = 0;
        double total = 0;
        for (int i = 0; i < amounts.length; i++) {
            double pv = amounts[i] * discount;
            double tau = tau0 + i;
            sum += pv * tau * (tau + 1.0);
            total += pv;
            discount *= v;
        }
        return sum * v * v / ((double) perYear * perYear) / total;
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