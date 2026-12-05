package com.yubi.bondpricing.domain;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Immutable annualized yield-to-maturity representation in decimal form (e.g., 0.065 = 6.5%).
 * Supports zero and negative yields provided compounding factors remain strictly positive.
 */
public final class Yield {

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private final BigDecimal annualRate;

    private Yield(BigDecimal annualRate) {
        this.annualRate = annualRate;
    }

    public static Yield ofDecimal(BigDecimal annualRate) {
        if (annualRate == null) {
            throw new PricingException("Yield rate must not be null");
        }
        return new Yield(annualRate);
    }

    public static Yield ofDecimal(String annualRate) {
        if (annualRate == null || annualRate.isBlank()) {
            throw new PricingException("Yield rate must not be blank");
        }
        try {
            return ofDecimal(new BigDecimal(annualRate.trim()));
        } catch (NumberFormatException ex) {
            throw new PricingException("Invalid decimal yield: " + annualRate);
        }
    }

    public static Yield ofPercent(BigDecimal percent) {
        if (percent == null) {
            throw new PricingException("Yield percentage must not be null");
        }
        return new Yield(percent.divide(HUNDRED, MathContexts.DECIMAL128));
    }

    public BigDecimal toPeriodicRate(int periodsPerYear) {
        if (periodsPerYear <= 0) {
            throw new PricingException("Periods per year must be positive: " + periodsPerYear);
        }
        BigDecimal periodic = annualRate.divide(BigDecimal.valueOf(periodsPerYear), MathContexts.DECIMAL128);
        if (BigDecimal.ONE.add(periodic, MathContexts.DECIMAL128).compareTo(BigDecimal.ZERO) <= 0) {
            throw new PricingException(
                    "Yield " + annualRate + " makes compounding factor (1 + y/f) <= 0 for frequency " + periodsPerYear);
        }
        return periodic;
    }

    public BigDecimal getAnnualRate() {
        return annualRate;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Yield yield)) return false;
        return annualRate.compareTo(yield.annualRate) == 0;
    }

    @Override
    public int hashCode() {
        return Objects.hash(annualRate.stripTrailingZeros());
    }

    @Override
    public String toString() {
        return annualRate.toPlainString();
    }
}
