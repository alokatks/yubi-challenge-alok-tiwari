package com.yubi.bondpricing.pricing;

import java.math.BigDecimal;

/**
 * Immutable pricing output containing dirty price, clean price, accrued interest, and derivative dP/dy.
 */
public record PriceResult(
        BigDecimal dirtyPrice,
        BigDecimal cleanPrice,
        BigDecimal accruedInterest,
        BigDecimal dPriceDYield,
        int remainingCashFlows,
        int compoundingFrequency
) {
}
