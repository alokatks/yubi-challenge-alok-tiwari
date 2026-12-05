package com.yubi.bondpricing.demand;

import java.math.BigDecimal;
import java.util.List;

/**
 * Complete demand-side price elasticity analysis: per-segment arc elasticities,
 * log-log OLS point elasticity, classification, and revenue-maximizing price point.
 */
public record DemandElasticityResult(
        List<ArcElasticitySegment> arcSegments,
        BigDecimal pointElasticity,
        BigDecimal logLogIntercept,
        BigDecimal rSquared,
        ElasticityClassification classification,
        BigDecimal revenueMaximizingPrice,
        BigDecimal maxObservedRevenue,
        BigDecimal linearFitOptimalPrice,
        String revenueOptimumNote
) {
}
