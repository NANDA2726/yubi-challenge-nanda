package com.nanda.bond.schedule;

import java.time.LocalDate;
import java.util.Objects;

/** One coupon period: interest accrues from accrualStart to accrualEnd (both unadjusted) and is paid on paymentDate. */
public record CouponPeriod(LocalDate accrualStart, LocalDate accrualEnd, LocalDate paymentDate) {

    public CouponPeriod {
        Objects.requireNonNull(accrualStart, "accrualStart must not be null");
        Objects.requireNonNull(accrualEnd, "accrualEnd must not be null");
        Objects.requireNonNull(paymentDate, "paymentDate must not be null");
        if (!accrualEnd.isAfter(accrualStart)) {
            throw new IllegalArgumentException("accrualEnd " + accrualEnd + " must be after accrualStart " + accrualStart);
        }
    }
}