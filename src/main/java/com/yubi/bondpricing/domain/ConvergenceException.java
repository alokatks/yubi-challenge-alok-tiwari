package com.yubi.bondpricing.domain;

/**
 * Thrown when the yield-from-price root finder cannot bracket or converge within limits.
 */
public class ConvergenceException extends BondPricingException {

    public ConvergenceException(String message) {
        super("SOLVER_CONVERGENCE_ERROR", message);
    }
}
