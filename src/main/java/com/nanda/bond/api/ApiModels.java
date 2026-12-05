package com.nanda.bond.api;

import com.nanda.bond.daycount.DayCountConvention;
import com.nanda.bond.pricing.Quote;
import com.nanda.bond.schedule.BusinessDayConvention;
import com.nanda.bond.schedule.Frequency;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Request and response shapes of the REST API. Dates are ISO yyyy-MM-dd; rates are decimals (0.06 = 6%). */
public final class ApiModels {

    private ApiModels() {
    }

    /** Term sheet. businessDay defaults to MODIFIED_FOLLOWING; holidays (optional) are added to the weekend calendar. */
    public record BondSpec(LocalDate issue,
                           LocalDate maturity,
                           BigDecimal couponRate,
                           Frequency frequency,
                           DayCountConvention dayCount,
                           BusinessDayConvention businessDay,
                           List<LocalDate> holidays) {
    }

    public record PriceRequest(BondSpec bond, LocalDate settlement, BigDecimal yield) {
    }

    public record YieldRequest(BondSpec bond, LocalDate settlement, BigDecimal cleanPrice) {
    }

    public record RiskRequest(BondSpec bond, LocalDate settlement, BigDecimal yield) {
    }

    public record ScheduleRequest(BondSpec bond) {
    }

    public record BatchPriceRequest(List<PriceRequest> requests) {
    }

    public record YieldResponse(BigDecimal yield) {
    }

    /** One batch result: either a quote (ok = true) or an error message (ok = false). */
    public record BatchItem(boolean ok, Quote quote, String error) {
        static BatchItem success(Quote quote) {
            return new BatchItem(true, quote, null);
        }

        static BatchItem failure(String error) {
            return new BatchItem(false, null, error);
        }
    }

    public record ErrorBody(String error, String message) {
    }
}