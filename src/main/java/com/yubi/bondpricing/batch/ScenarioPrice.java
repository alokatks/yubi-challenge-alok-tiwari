package com.yubi.bondpricing.batch;

import java.math.BigDecimal;

/**
 * Immutable priced outcome for a single bond under a single yield scenario.
 */
public record ScenarioPrice(
        BigDecimal yield,
        BigDecimal dirtyPrice,
        BigDecimal cleanPrice,
        BigDecimal accruedInterest
) {
}
