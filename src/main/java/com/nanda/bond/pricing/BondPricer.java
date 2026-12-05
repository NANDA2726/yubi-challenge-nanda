package com.nanda.bond.pricing;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Objects;

/** Price from yield, yield from price, and risk measures. Stateless, so safe to call from any thread. */
public final class BondPricer {

    private static final int PRICE_SCALE = CashFlowModel.MONEY_SCALE;
    private static final int YIELD_SCALE = 10;
    private static final int MAX_ITERATIONS = 200;

    /** Supported yield range is [-99%, +inf). Far wider than any real market, and it rejects nonsense inputs. */
    static final double MIN_YIELD = -0.99;

    private BondPricer() {
    }

    public static Quote priceFromYield(Bond bond, LocalDate settlement, BigDecimal yield) {
        CashFlowModel model = CashFlowModel.build(bond, settlement);
        return quote(model, validYield(yield));
    }

    public static BigDecimal yieldFromCleanPrice(Bond bond, LocalDate settlement, BigDecimal cleanPrice) {
        Objects.requireNonNull(cleanPrice, "cleanPrice must not be null");
        if (cleanPrice.signum() <= 0) {
            throw new IllegalArgumentException("clean price must be positive, got " + cleanPrice);
        }
        CashFlowModel model = CashFlowModel.build(bond, settlement);
        double targetDirty = cleanPrice.add(model.accruedInterest()).doubleValue();
        double y = solveYield(model, targetDirty);
        return BigDecimal.valueOf(y).setScale(YIELD_SCALE, RoundingMode.HALF_EVEN);
    }

    public static Risk risk(Bond bond, LocalDate settlement, BigDecimal yield) {
        CashFlowModel model = CashFlowModel.build(bond, settlement);
        double y = validYield(yield);
        double mac = model.macaulayDuration(y);
        double mod = mac / (1.0 + y / model.perYear());
        return new Risk(round(mac), round(mod), round(model.convexity(y)));
    }

    static Quote quote(CashFlowModel model, double y) {
        BigDecimal dirty = round(model.dirtyPrice(y));
        BigDecimal accrued = model.accruedInterest();
        return new Quote(dirty.subtract(accrued), accrued, dirty);
    }

    /**
     * Newton's method safeguarded by bisection. Price is strictly decreasing in yield, so the root is unique;
     * the bracket [lo, hi] always contains it, and any Newton step leaving the bracket is replaced by its midpoint.
     * Each iteration evaluates price and slope together (one pow per cash flow).
     */
    static double solveYield(CashFlowModel model, double target) {
        double lo = MIN_YIELD;
        if (!(model.dirtyPrice(lo) >= target)) {
            throw new IllegalArgumentException("price " + target + " is too high: it would need a yield below "
                    + MIN_YIELD);
        }
        double hi = 1.0;
        for (int guard = 0; model.dirtyPrice(hi) > target; guard++) {
            hi *= 2.0;
            if (guard > 40) {
                throw new IllegalArgumentException("price " + target + " is too low: no finite yield reproduces it");
            }
        }

        double y = Math.min(Math.max(0.05, lo + 1e-6), hi);
        double tolerance = 1e-12 * Math.max(1.0, target);
        for (int i = 0; i < MAX_ITERATIONS; i++) {
            CashFlowModel.PriceAndSlope ps = model.priceAndSlope(y);
            double gap = ps.price() - target;
            if (Math.abs(gap) <= tolerance) {
                return y;
            }
            if (gap > 0) {
                lo = y;
            } else {
                hi = y;
            }
            double next = y - gap / ps.slope();
            if (!(next > lo && next < hi)) {
                next = 0.5 * (lo + hi);
            }
            if (hi - lo < 1e-15) {
                return next;
            }
            y = next;
        }
        throw new IllegalStateException("yield solver did not converge for price " + target);
    }

    private static double validYield(BigDecimal yield) {
        Objects.requireNonNull(yield, "yield must not be null");
        double y = yield.doubleValue();
        if (!(y >= MIN_YIELD)) {
            throw new IllegalArgumentException("yield " + yield + " is below the supported minimum of " + MIN_YIELD);
        }
        return y;
    }

    private static BigDecimal round(double value) {
        return BigDecimal.valueOf(value).setScale(PRICE_SCALE, RoundingMode.HALF_EVEN);
    }
}