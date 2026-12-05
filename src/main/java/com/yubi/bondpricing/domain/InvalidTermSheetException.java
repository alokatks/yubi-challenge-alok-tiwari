package com.yubi.bondpricing.domain;

/**
 * Thrown when a term sheet or calendar violates domain invariants (never silently corrected).
 */
public class InvalidTermSheetException extends BondPricingException {

    public InvalidTermSheetException(String message) {
        super("INVALID_TERM_SHEET", message);
    }
}
