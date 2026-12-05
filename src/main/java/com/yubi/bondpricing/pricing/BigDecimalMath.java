package com.yubi.bondpricing.pricing;

import com.yubi.bondpricing.domain.MathContexts;
import com.yubi.bondpricing.domain.PricingException;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/**
 * Arbitrary-precision elementary math ({@code ln}, {@code exp}, {@code pow}) on {@link BigDecimal}
 * using guard digits and {@link RoundingMode#HALF_EVEN}, avoiding IEEE-754 {@code double} in the
 * reference pricing path.
 */
public final class BigDecimalMath {

    private static final MathContext GUARD_MC = new MathContext(44, RoundingMode.HALF_EVEN);
    private static final BigDecimal TWO = BigDecimal.valueOf(2);
    private static final BigDecimal HALF = new BigDecimal("0.5");
    private static final BigDecimal LN_2 = computeLn2();

    private BigDecimalMath() {
    }

    private static BigDecimal computeLn2() {
        // Compute ln(2) = 2 * sum_{n=0..} (1 / ((2n+1) * 3^(2n+1))) to 44 digits
        BigDecimal third = BigDecimal.ONE.divide(BigDecimal.valueOf(3), GUARD_MC);
        BigDecimal thirdSq = third.multiply(third, GUARD_MC);
        BigDecimal termPower = third;
        BigDecimal sum = BigDecimal.ZERO;
        BigDecimal eps = BigDecimal.ONE.movePointLeft(GUARD_MC.getPrecision() + 2);
        for (int n = 0; n < 200; n++) {
            BigDecimal term = termPower.divide(BigDecimal.valueOf(2L * n + 1L), GUARD_MC);
            sum = sum.add(term, GUARD_MC);
            if (term.abs().compareTo(eps) <= 0) {
                break;
            }
            termPower = termPower.multiply(thirdSq, GUARD_MC);
        }
        return TWO.multiply(sum, GUARD_MC);
    }

    public static BigDecimal ln(BigDecimal x, MathContext mc) {
        if (x == null || x.compareTo(BigDecimal.ZERO) <= 0) {
            throw new PricingException("ln argument must be strictly positive, got " + x);
        }
        if (x.compareTo(BigDecimal.ONE) == 0) {
            return BigDecimal.ZERO;
        }
        MathContext workMc = new MathContext(mc.getPrecision() + 10, RoundingMode.HALF_EVEN);
        BigDecimal eps = BigDecimal.ONE.movePointLeft(workMc.getPrecision() + 2);

        // Reduce x = m * 2^k with m in [0.707, 1.414] -> rapid artanh convergence
        BigDecimal m = x;
        int k = 0;
        BigDecimal upper = new BigDecimal("1.414213562373095");
        BigDecimal lower = new BigDecimal("0.7071067811865475");
        while (m.compareTo(upper) > 0) {
            m = m.multiply(HALF, workMc);
            k++;
        }
        while (m.compareTo(lower) < 0) {
            m = m.multiply(TWO, workMc);
            k--;
        }

        BigDecimal y = m.subtract(BigDecimal.ONE, workMc)
                .divide(m.add(BigDecimal.ONE, workMc), workMc);
        BigDecimal y2 = y.multiply(y, workMc);
        BigDecimal yPow = y;
        BigDecimal sum = BigDecimal.ZERO;
        for (int n = 0; n < 500; n++) {
            BigDecimal term = yPow.divide(BigDecimal.valueOf(2L * n + 1L), workMc);
            sum = sum.add(term, workMc);
            if (term.abs().compareTo(eps) <= 0) {
                break;
            }
            yPow = yPow.multiply(y2, workMc);
        }
        BigDecimal lnM = TWO.multiply(sum, workMc);
        BigDecimal result = k == 0
                ? lnM
                : lnM.add(BigDecimal.valueOf(k).multiply(LN_2, workMc), workMc);
        return result.round(mc);
    }

    public static BigDecimal exp(BigDecimal x, MathContext mc) {
        if (x == null) {
            throw new PricingException("exp argument must not be null");
        }
        if (x.compareTo(BigDecimal.ZERO) == 0) {
            return BigDecimal.ONE;
        }
        MathContext workMc = new MathContext(mc.getPrecision() + 10, RoundingMode.HALF_EVEN);
        BigDecimal eps = BigDecimal.ONE.movePointLeft(workMc.getPrecision() + 2);

        // Halve x until |u| <= 1/64 so Taylor series converges in ~12 terms
        BigDecimal u = x;
        int halvings = 0;
        BigDecimal threshold = BigDecimal.ONE.divide(BigDecimal.valueOf(64), workMc);
        while (u.abs().compareTo(threshold) > 0) {
            u = u.multiply(HALF, workMc);
            halvings++;
            if (halvings > 60) {
                throw new PricingException("exp argument out of range: " + x);
            }
        }

        BigDecimal sum = BigDecimal.ONE;
        BigDecimal term = BigDecimal.ONE;
        for (int n = 1; n < 200; n++) {
            term = term.multiply(u, workMc).divide(BigDecimal.valueOf(n), workMc);
            sum = sum.add(term, workMc);
            if (term.abs().compareTo(eps) <= 0) {
                break;
            }
        }

        for (int i = 0; i < halvings; i++) {
            sum = sum.multiply(sum, workMc);
        }
        return sum.round(mc);
    }

    public static BigDecimal pow(BigDecimal base, BigDecimal exponent, MathContext mc) {
        if (base == null || exponent == null) {
            throw new PricingException("pow arguments must not be null");
        }
        if (base.compareTo(BigDecimal.ZERO) <= 0) {
            throw new PricingException("pow base must be strictly positive, got " + base);
        }
        if (exponent.compareTo(BigDecimal.ZERO) == 0 || base.compareTo(BigDecimal.ONE) == 0) {
            return BigDecimal.ONE;
        }

        BigDecimal stripped = exponent.stripTrailingZeros();
        if (stripped.scale() <= 0) {
            int intExp = stripped.intValueExact();
            return intPow(base, intExp, mc);
        }

        MathContext workMc = new MathContext(mc.getPrecision() + 10, RoundingMode.HALF_EVEN);
        BigDecimal[] parts = exponent.divideAndRemainder(BigDecimal.ONE);
        int intPart = parts[0].intValueExact();
        BigDecimal fracPart = parts[1];

        BigDecimal intPowVal = intPow(base, intPart, workMc);
        BigDecimal fracPowVal = exp(fracPart.multiply(ln(base, workMc), workMc), workMc);
        return intPowVal.multiply(fracPowVal, workMc).round(mc);
    }

    /**
     * Computes {@code base^exponent} reusing a precomputed {@code ln(base)} across multiple exponents.
     */
    public static BigDecimal powWithLn(
            BigDecimal base, BigDecimal lnBase, BigDecimal exponent, MathContext mc) {
        if (exponent.compareTo(BigDecimal.ZERO) == 0 || base.compareTo(BigDecimal.ONE) == 0) {
            return BigDecimal.ONE;
        }
        BigDecimal stripped = exponent.stripTrailingZeros();
        if (stripped.scale() <= 0) {
            return intPow(base, stripped.intValueExact(), mc);
        }
        MathContext workMc = new MathContext(mc.getPrecision() + 10, RoundingMode.HALF_EVEN);
        BigDecimal[] parts = exponent.divideAndRemainder(BigDecimal.ONE);
        int intPart = parts[0].intValueExact();
        BigDecimal fracPart = parts[1];
        BigDecimal intPowVal = intPow(base, intPart, workMc);
        BigDecimal fracPowVal = exp(fracPart.multiply(lnBase, workMc), workMc);
        return intPowVal.multiply(fracPowVal, workMc).round(mc);
    }

    public static BigDecimal intPow(BigDecimal base, int exponent, MathContext mc) {
        if (exponent == 0) {
            return BigDecimal.ONE;
        }
        if (exponent > 0) {
            return base.pow(exponent, mc);
        }
        MathContext workMc = new MathContext(mc.getPrecision() + 6, RoundingMode.HALF_EVEN);
        BigDecimal positive = base.pow(-exponent, workMc);
        return BigDecimal.ONE.divide(positive, mc);
    }

    public static BigDecimal decimal128Pow(BigDecimal base, BigDecimal exponent) {
        return pow(base, exponent, MathContexts.DECIMAL128);
    }
}
