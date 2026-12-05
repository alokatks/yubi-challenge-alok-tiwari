package com.yubi.bondpricing.pricing;

import com.yubi.bondpricing.domain.Yield;

import java.math.BigDecimal;

/**
 * Result of solving yield-to-maturity from a target price, including solver diagnostics.
 */
public record YieldSolveResult(
        Yield yield,
        int iterations,
        SolverMethod method,
        BigDecimal priceResidual
) {
    public enum SolverMethod {
        NEWTON_RAPHSON,
        BRENT_FALLBACK
    }
}
