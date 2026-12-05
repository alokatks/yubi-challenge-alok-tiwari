package com.yubi.bondpricing.domain;

/**
 * Thrown when a demand curve input is degenerate (single point, non-positive values, non-monotone).
 */
public class InvalidDemandCurveException extends BondPricingException {

    public InvalidDemandCurveException(String message) {
        super("INVALID_DEMAND_CURVE", message);
    }
}
