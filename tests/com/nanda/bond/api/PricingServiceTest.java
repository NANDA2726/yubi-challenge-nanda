package com.nanda.bond.api;

import com.nanda.bond.api.ApiModels.*;
import com.nanda.bond.daycount.DayCountConvention;
import com.nanda.bond.pricing.Quote;
import com.nanda.bond.pricing.Risk;
import com.nanda.bond.schedule.BusinessDayConvention;
import com.nanda.bond.schedule.CouponPeriod;
import com.nanda.bond.schedule.Frequency;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PricingServiceTest {

    private final PricingService service = new PricingService();

    private static LocalDate d(int y, int m, int day) {
        return LocalDate.of(y, m, day);
    }

    private static BondSpec fiveYearSixPercent() {
        return new BondSpec(d(2024, 1, 15), d(2029, 1, 15), new BigDecimal("0.06"),
                Frequency.SEMI_ANNUAL, DayCountConvention.THIRTY_360_BOND_BASIS, null, null);
    }

    private static PriceRequest priceAt(String yield) {
        return new PriceRequest(fiveYearSixPercent(), d(2024, 1, 15), new BigDecimal(yield));
    }

    @Test
    void priceMatchesTheEngineReferenceValue() {
        Quote q = service.price(priceAt("0.05"));
        assertEquals(0, new BigDecimal("104.37603197").compareTo(q.dirtyPrice()));
    }

    @Test
    void yieldFromPriceRoundTrips() {
        Quote q = service.price(priceAt("0.0731"));
        BigDecimal y = service.yieldFromPrice(new YieldRequest(fiveYearSixPercent(), d(2024, 1, 15), q.cleanPrice()));
        assertEquals(0.0731, y.doubleValue(), 1e-8);
    }

    @Test
    void riskIsAvailable() {
        Risk r = service.risk(new RiskRequest(fiveYearSixPercent(), d(2024, 1, 15), new BigDecimal("0.05")));
        assertEquals(0, new BigDecimal("4.40840759").compareTo(r.macaulayDuration()));
    }

    @Test
    void businessDayDefaultsToModifiedFollowing() {
        // 31 Aug 2024 is a Saturday: Modified Following pays on Friday 30 Aug.
        BondSpec spec = new BondSpec(d(2024, 3, 1), d(2024, 8, 31), new BigDecimal("0.06"),
                Frequency.SEMI_ANNUAL, DayCountConvention.ACT_365F, null, null);
        List<CouponPeriod> p = service.schedule(new ScheduleRequest(spec));
        assertEquals(1, p.size());
        assertEquals(d(2024, 8, 30), p.get(0).paymentDate());
        assertEquals(d(2024, 8, 31), p.get(0).accrualEnd());
    }

    @Test
    void suppliedHolidaysMovePaymentDates() {
        // 30 Aug 2024 (Friday) is a holiday; Following would reach September, so Modified Following steps back to Thursday.
        BondSpec spec = new BondSpec(d(2024, 3, 1), d(2024, 8, 30), new BigDecimal("0.06"),
                Frequency.SEMI_ANNUAL, DayCountConvention.ACT_365F, BusinessDayConvention.MODIFIED_FOLLOWING,
                List.of(d(2024, 8, 30)));
        List<CouponPeriod> p = service.schedule(new ScheduleRequest(spec));
        assertEquals(d(2024, 8, 29), p.get(0).paymentDate());
    }

    @Test
    void missingRequiredFieldsAreRejectedWithTheFieldName() {
        IllegalArgumentException noYield = assertThrows(IllegalArgumentException.class,
                () -> service.price(new PriceRequest(fiveYearSixPercent(), d(2024, 1, 15), null)));
        assertTrue(noYield.getMessage().contains("yield"), noYield.getMessage());

        BondSpec noRate = new BondSpec(d(2024, 1, 15), d(2029, 1, 15), null, Frequency.ANNUAL,
                DayCountConvention.ACT_365F, null, null);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> service.price(new PriceRequest(noRate, d(2024, 1, 15), new BigDecimal("0.05"))));
        assertTrue(e.getMessage().contains("couponRate"), e.getMessage());

        assertThrows(IllegalArgumentException.class, () -> service.price(null));
        assertThrows(IllegalArgumentException.class, () -> service.schedule(new ScheduleRequest(null)));
    }

    @Test
    void batchKeepsOrderAndIsolatesBadItems() {
        List<PriceRequest> items = List.of(priceAt("0.05"), priceAt("-5"), priceAt("0.07"));
        List<BatchItem> out = service.priceBatch(new BatchPriceRequest(items));
        assertEquals(3, out.size());
        assertTrue(out.get(0).ok());
        assertFalse(out.get(1).ok());
        assertNotNull(out.get(1).error());
        assertTrue(out.get(2).ok());
        assertEquals(service.price(priceAt("0.07")), out.get(2).quote());
    }

    @Test
    void largeParallelBatchEqualsSequentialResultsInTheSameOrder() {
        List<PriceRequest> items = new ArrayList<>();
        for (int i = 0; i < 3000; i++) {
            items.add(new PriceRequest(fiveYearSixPercent(), d(2024, 1, 15).plusDays(i % 1500),
                    BigDecimal.valueOf(100 + i % 1400, 4)));
        }
        List<BatchItem> parallel = service.priceBatch(new BatchPriceRequest(items));
        assertEquals(items.size(), parallel.size());
        for (int i = 0; i < items.size(); i++) {
            assertTrue(parallel.get(i).ok(), "item " + i);
            assertEquals(service.price(items.get(i)), parallel.get(i).quote(), "item " + i);
        }
    }

    @Test
    void batchSizeIsBounded() {
        assertThrows(IllegalArgumentException.class, () -> service.priceBatch(new BatchPriceRequest(List.of())));
        assertThrows(IllegalArgumentException.class, () -> service.priceBatch(new BatchPriceRequest(null)));
        List<PriceRequest> tooMany = new ArrayList<>();
        for (int i = 0; i <= PricingService.MAX_BATCH_SIZE; i++) {
            tooMany.add(priceAt("0.05"));
        }
        assertThrows(IllegalArgumentException.class, () -> service.priceBatch(new BatchPriceRequest(tooMany)));
    }

    @Test
    void holidayListIsBounded() {
        List<LocalDate> many = new ArrayList<>();
        for (int i = 0; i <= PricingService.MAX_HOLIDAYS; i++) {
            many.add(d(2000, 1, 1).plusDays(i));
        }
        BondSpec spec = new BondSpec(d(2024, 1, 15), d(2029, 1, 15), new BigDecimal("0.06"), Frequency.ANNUAL,
                DayCountConvention.ACT_365F, null, many);
        assertThrows(IllegalArgumentException.class, () -> service.schedule(new ScheduleRequest(spec)));
    }
}