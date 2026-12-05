package com.yubi.bondpricing.pricing;

import com.yubi.bondpricing.domain.PricingException;

import java.math.BigDecimal;

/**
 * Configuration for the yield-from-price root solver.
 */
public record SolverConfig(
        BigDecimal tolerance,
        int maxIterations,
        int maxNewtonSteps
) {
    public SolverConfig {
        if (tolerance == null || tolerance.compareTo(BigDecimal.ZERO) <= 0) {
            throw new PricingException("Solver tolerance must be > 0, got " + tolerance);
        }
        if (maxIterations < 1) {
            throw new PricingException("Solver maxIterations must be >= 1, got " + maxIterations);
        }
        if (maxNewtonSteps < 0) {
            throw new PricingException("Solver maxNewtonSteps must be >= 0, got " + maxNewtonSteps);
        }
    }

    public static SolverConfig defaults() {
        return new SolverConfig(new BigDecimal("1e-12"), 100, 20);
    }
}
