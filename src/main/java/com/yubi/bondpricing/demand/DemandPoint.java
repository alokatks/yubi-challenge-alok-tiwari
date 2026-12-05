package com.yubi.bondpricing.demand;

import com.yubi.bondpricing.domain.InvalidDemandCurveException;

import java.math.BigDecimal;

/**
 * Immutable (price, quantity) observation on a bond auction ladder or demand curve.
 */
public record DemandPoint(BigDecimal price, BigDecimal quantity) {

    public DemandPoint {
        if (price == null || price.compareTo(BigDecimal.ZERO) <= 0) {
            throw new InvalidDemandCurveException("Demand point price must be > 0, got " + price);
        }
        if (quantity == null || quantity.compareTo(BigDecimal.ZERO) <= 0) {
            throw new InvalidDemandCurveException("Demand point quantity must be > 0, got " + quantity);
        }
    }

    public static DemandPoint of(String price, String quantity) {
        try {
            return new DemandPoint(new BigDecimal(price.trim()), new BigDecimal(quantity.trim()));
        } catch (NullPointerException | NumberFormatException ex) {
            throw new InvalidDemandCurveException("Invalid numeric demand point: (" + price + ", " + quantity + ")");
        }
    }
}
