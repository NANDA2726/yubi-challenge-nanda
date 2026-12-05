package com.nanda.bond.pricing;

import java.math.BigDecimal;

/** Duration measures in years, convexity in years squared; each rounded to 8 decimals. */
public record Risk(BigDecimal macaulayDuration, BigDecimal modifiedDuration, BigDecimal convexity) {
}