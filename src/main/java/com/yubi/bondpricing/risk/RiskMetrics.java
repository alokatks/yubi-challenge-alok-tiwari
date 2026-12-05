package com.yubi.bondpricing.risk;

import java.math.BigDecimal;

/**
 * Immutable analytical bond risk metrics including yield elasticity of price.
 */
public record RiskMetrics(
        BigDecimal dirtyPrice,
        BigDecimal cleanPrice,
        BigDecimal accruedInterest,
        BigDecimal macaulayDuration,
        BigDecimal modifiedDuration,
        BigDecimal convexity,
        BigDecimal dv01,
        BigDecimal yieldElasticity,
        boolean yieldElasticityDefined
) {
}
