package com.nanda.bond.api;

import com.nanda.bond.api.ApiModels.*;
import com.nanda.bond.pricing.Bond;
import com.nanda.bond.pricing.BondPricer;
import com.nanda.bond.pricing.Quote;
import com.nanda.bond.pricing.Risk;
import com.nanda.bond.schedule.BusinessDayConvention;
import com.nanda.bond.schedule.CouponPeriod;
import com.nanda.bond.schedule.HolidayCalendar;
import com.nanda.bond.schedule.ScheduleGenerator;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.stream.IntStream;

/**
 * Validates API requests, maps them to domain objects and calls the pricing engine.
 * Stateless, so one instance can serve any number of threads. Framework-free so it is unit-testable on its own.
 */
public final class PricingService {

    public static final int MAX_BATCH_SIZE = 10_000;
    static final int MAX_HOLIDAYS = 10_000;

    public Quote price(PriceRequest request) {
        PriceRequest r = required(request, "request body");
        Bond bond = toBond(r.bond());
        return BondPricer.priceFromYield(bond, required(r.settlement(), "settlement"), required(r.yield(), "yield"));
    }

    public BigDecimal yieldFromPrice(YieldRequest request) {
        YieldRequest r = required(request, "request body");
        Bond bond = toBond(r.bond());
        return BondPricer.yieldFromCleanPrice(bond, required(r.settlement(), "settlement"),
                required(r.cleanPrice(), "cleanPrice"));
    }

    public Risk risk(RiskRequest request) {
        RiskRequest r = required(request, "request body");
        Bond bond = toBond(r.bond());
        return BondPricer.risk(bond, required(r.settlement(), "settlement"), required(r.yield(), "yield"));
    }

    public List<CouponPeriod> schedule(ScheduleRequest request) {
        Bond bond = toBond(required(request, "request body").bond());
        return ScheduleGenerator.generate(bond.issue(), bond.maturity(), bond.frequency(),
                bond.businessDay(), bond.calendar());
    }

    /**
     * Prices many bonds in parallel. Results come back in request order, and one bad item
     * produces an error entry for that item only; it never fails the whole batch.
     */
    public List<BatchItem> priceBatch(BatchPriceRequest request) {
        List<PriceRequest> items = required(required(request, "request body").requests(), "requests");
        if (items.isEmpty()) {
            throw new IllegalArgumentException("'requests' must not be empty");
        }
        if (items.size() > MAX_BATCH_SIZE) {
            throw new IllegalArgumentException("'requests' has " + items.size() + " items; the maximum is " + MAX_BATCH_SIZE);
        }
        return IntStream.range(0, items.size()).parallel()
                .mapToObj(i -> priceOne(items.get(i)))
                .toList();
    }

    private BatchItem priceOne(PriceRequest request) {
        try {
            return BatchItem.success(price(request));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return BatchItem.failure(e.getMessage());
        }
    }

    Bond toBond(BondSpec spec) {
        BondSpec s = required(spec, "bond");
        BusinessDayConvention businessDay = s.businessDay() == null ? BusinessDayConvention.MODIFIED_FOLLOWING : s.businessDay();
        List<LocalDate> holidays = s.holidays();
        if (holidays != null && holidays.size() > MAX_HOLIDAYS) {
            throw new IllegalArgumentException("'holidays' has " + holidays.size() + " dates; the maximum is " + MAX_HOLIDAYS);
        }
        if (holidays != null && holidays.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("'holidays' must not contain null");
        }
        HolidayCalendar calendar = (holidays == null || holidays.isEmpty())
                ? HolidayCalendar.weekendsOnly()
                : HolidayCalendar.withHolidays(holidays);
        return new Bond(required(s.issue(), "bond.issue"), required(s.maturity(), "bond.maturity"),
                required(s.couponRate(), "bond.couponRate"), required(s.frequency(), "bond.frequency"),
                required(s.dayCount(), "bond.dayCount"), businessDay, calendar);
    }

    private static <T> T required(T value, String name) {
        if (value == null) {
            throw new IllegalArgumentException("'" + name + "' is required");
        }
        return value;
    }
}