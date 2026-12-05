package com.yubi.bondpricing.pricing;

import com.yubi.bondpricing.domain.PricingException;

import java.math.BigDecimal;

/**
 * Immutable (tenorYears, annualZeroRate) curve knot point.
 */
public record CurvePoint(BigDecimal tenorYears, BigDecimal rate) {

    public CurvePoint {
        if (tenorYears == null || tenorYears.compareTo(BigDecimal.ZERO) <= 0) {
            throw new PricingException("Curve tenorYears must be > 0, got " + tenorYears);
        }
        if (rate == null) {
            throw new PricingException("Curve rate must not be null");
        }
    }

    public static CurvePoint of(String tenorYears, String rate) {
        try {
            return new CurvePoint(new BigDecimal(tenorYears.trim()), new BigDecimal(rate.trim()));
        } catch (NullPointerException | NumberFormatException ex) {
            throw new PricingException("Invalid curve point: (" + tenorYears + ", " + rate + ")");
        }
    }
}
