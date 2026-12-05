package com.nanda.bond.pricing;

import java.math.BigDecimal;

/** Prices per 100 nominal, rounded to 8 decimals (HALF_EVEN). Invariant: dirty == clean + accrued, exactly. */
public record Quote(BigDecimal cleanPrice, BigDecimal accruedInterest, BigDecimal dirtyPrice) {
}