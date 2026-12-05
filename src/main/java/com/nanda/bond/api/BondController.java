package com.nanda.bond.api;

import com.nanda.bond.api.ApiModels.*;
import com.nanda.bond.pricing.Quote;
import com.nanda.bond.pricing.Risk;
import com.nanda.bond.schedule.CouponPeriod;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Thin HTTP layer: all validation and logic live in PricingService. */
@RestController
@RequestMapping("/api/v1")
public class BondController {

    private final PricingService service = new PricingService();

    @PostMapping("/price")
    public Quote price(@RequestBody PriceRequest request) {
        return service.price(request);
    }

    @PostMapping("/yield")
    public YieldResponse yieldFromPrice(@RequestBody YieldRequest request) {
        return new YieldResponse(service.yieldFromPrice(request));
    }

    @PostMapping("/risk")
    public Risk risk(@RequestBody RiskRequest request) {
        return service.risk(request);
    }

    @PostMapping("/schedule")
    public List<CouponPeriod> schedule(@RequestBody ScheduleRequest request) {
        return service.schedule(request);
    }

    @PostMapping("/batch/price")
    public List<BatchItem> priceBatch(@RequestBody BatchPriceRequest request) {
        return service.priceBatch(request);
    }
}