package com.yubi.bondpricing.domain;

/**
 * Thrown when pricing inputs (settlement date, yield domain, curve bounds) are invalid.
 */
public class PricingException extends BondPricingException {

    public PricingException(String message) {
        super("PRICING_ERROR", message);
    }

    public PricingException(String message, Throwable cause) {
        super("PRICING_ERROR", message, cause);
    }
}
