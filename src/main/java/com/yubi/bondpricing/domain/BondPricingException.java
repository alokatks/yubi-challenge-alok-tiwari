package com.yubi.bondpricing.domain;

/**
 * Base typed runtime exception for all domain, pricing, convergence, and market data errors.
 */
public class BondPricingException extends RuntimeException {

    private final String errorCode;

    public BondPricingException(String errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public BondPricingException(String errorCode, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode;
    }

    public String getErrorCode() {
        return errorCode;
    }
}
