package com.yubi.bondpricing.batch;

import java.util.List;

/**
 * Immutable batch pricing result for one bond across all requested yield scenarios.
 */
public record BatchBondResult(
        String bondId,
        int cashFlowCount,
        List<ScenarioPrice> scenarios
) {
}
