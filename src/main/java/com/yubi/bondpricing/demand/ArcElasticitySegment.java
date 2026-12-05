package com.yubi.bondpricing.demand;

import java.math.BigDecimal;

/**
 * Midpoint arc elasticity between two adjacent demand points.
 */
public record ArcElasticitySegment(
        BigDecimal fromPrice,
        BigDecimal toPrice,
        BigDecimal fromQuantity,
        BigDecimal toQuantity,
        BigDecimal arcElasticity,
        ElasticityClassification classification
) {
}
