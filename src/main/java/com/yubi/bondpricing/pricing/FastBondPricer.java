package com.yubi.bondpricing.pricing;

import com.yubi.bondpricing.domain.Bond;
import com.yubi.bondpricing.domain.ConvergenceException;
import com.yubi.bondpricing.domain.PricingException;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Objects;

/**
 * High-throughput primitive {@code double[]} fast-path pricer for bulk scenario analysis.
 * Clearly separated from the reference {@link BigDecimal} {@link BondPricer}; parity is
 * verified against {@link BondPricer} within {@code 1e-9} relative tolerance in tests.
 */
public final class FastBondPricer {

    private FastBondPricer() {
    }

    /**
     * Immutable primitive-array representation of a bond schedule for a fixed settlement date.
     */
    public static final class CompiledBond {
        private final int compoundingFrequency;
        private final double accruedInterest;
        private final double[] amounts;
        private final double[] exponents;
        private final double[] deltaExponents;
        private final boolean[] unitStep;

        private CompiledBond(
                int compoundingFrequency,
                double accruedInterest,
                double[] amounts,
                double[] exponents,
                double[] deltaExponents) {
            this.compoundingFrequency = compoundingFrequency;
            this.accruedInterest = accruedInterest;
            this.amounts = amounts;
            this.exponents = exponents;
            this.deltaExponents = deltaExponents;
            this.unitStep = new boolean[deltaExponents.length];
            for (int i = 0; i < deltaExponents.length; i++) {
                this.unitStep[i] = Math.abs(deltaExponents[i] - 1.0) <= 1e-12;
            }
        }

        public int compoundingFrequency() {
            return compoundingFrequency;
        }

        public double accruedInterest() {
            return accruedInterest;
        }

        public int size() {
            return amounts.length;
        }

        public double[] amountsCopy() {
            return Arrays.copyOf(amounts, amounts.length);
        }

        public double[] exponentsCopy() {
            return Arrays.copyOf(exponents, exponents.length);
        }
    }

    public record FastPrice(double dirtyPrice, double cleanPrice, double accruedInterest, double dPriceDYield) {
    }

    public static CompiledBond compile(Bond bond, LocalDate settlementDate) {
        DiscountSchedule ds = DiscountSchedule.compile(bond, settlementDate);
        return compile(ds);
    }

    public static CompiledBond compile(DiscountSchedule ds) {
        Objects.requireNonNull(ds, "DiscountSchedule must not be null");
        return new CompiledBond(
                ds.getCompoundingFrequency(),
                ds.getAccruedInterest().doubleValue(),
                ds.amountsAsDoubles(),
                ds.exponentsAsDoubles(),
                ds.deltaExponentsAsDoubles());
    }

    public static FastPrice price(CompiledBond bond, double annualYield) {
        if (!Double.isFinite(annualYield)) {
            throw new PricingException("Yield must be finite, got " + annualYield);
        }
        int f = bond.compoundingFrequency;
        double onePlusR = 1.0 + annualYield / f;
        if (!(onePlusR > 0.0)) {
            throw new PricingException("Yield " + annualYield + " makes (1 + y/f) <= 0");
        }
        double invOnePlusR = 1.0 / onePlusR;
        double[] amounts = bond.amounts;
        double[] exponents = bond.exponents;
        double[] deltas = bond.deltaExponents;
        boolean[] unitStep = bond.unitStep;

        double dirty = 0.0;
        double weighted = 0.0;
        double df = Math.pow(onePlusR, -exponents[0]);

        for (int k = 0; k < amounts.length; k++) {
            if (k > 0) {
                df = unitStep[k] ? df * invOnePlusR : df * Math.pow(onePlusR, -deltas[k]);
            }
            double pv = amounts[k] * df;
            dirty += pv;
            weighted += exponents[k] * pv;
        }

        double clean = dirty - bond.accruedInterest;
        double dPdy = -weighted / (f * onePlusR);
        return new FastPrice(dirty, clean, bond.accruedInterest, dPdy);
    }

    public static double solveYieldFromDirtyPrice(CompiledBond bond, double targetDirtyPrice, double initialGuess) {
        if (!Double.isFinite(targetDirtyPrice) || targetDirtyPrice <= 0.0) {
            throw new ConvergenceException("Target dirty price must be finite and > 0: " + targetDirtyPrice);
        }
        int f = bond.compoundingFrequency;
        double loBound = -f + 1e-9;
        double y = Math.max(loBound, Math.min(5.0, Double.isFinite(initialGuess) ? initialGuess : 0.05));
        double tol = 1e-12;
        double priceTol = tol * Math.max(1.0, targetDirtyPrice);

        double yLo = Double.NaN;
        double yHi = Double.NaN;

        for (int iter = 0; iter < 20; iter++) {
            FastPrice p = price(bond, y);
            double g = p.dirtyPrice - targetDirtyPrice;
            if (g > 0) {
                yLo = y;
            } else if (g < 0) {
                yHi = y;
            } else {
                return y;
            }
            if (Math.abs(g) <= priceTol) {
                return y;
            }
            if (p.dPriceDYield == 0.0) {
                break;
            }
            double next = y - g / p.dPriceDYield;
            if (!(next > -f) || (!Double.isNaN(yLo) && next <= yLo) || (!Double.isNaN(yHi) && next >= yHi)) {
                break;
            }
            if (Math.abs(next - y) <= tol) {
                return next;
            }
            y = next;
        }

        double lo = Double.isNaN(yLo) ? y : yLo;
        while (Double.isNaN(yLo)) {
            lo = 0.5 * (lo - f);
            if (lo <= -f) {
                throw new ConvergenceException("Fast solver failed to bracket lower yield");
            }
            if (price(bond, lo).dirtyPrice >= targetDirtyPrice) {
                yLo = lo;
            } else {
                yHi = lo;
            }
        }
        double hi = Double.isNaN(yHi) ? Math.max(0.0, y) : yHi;
        double step = 0.1;
        while (Double.isNaN(yHi)) {
            hi += step;
            step *= 2.0;
            if (price(bond, hi).dirtyPrice <= targetDirtyPrice) {
                yHi = hi;
            } else {
                yLo = hi;
            }
            if (step > 1e6) {
                throw new ConvergenceException("Fast solver failed to bracket upper yield");
            }
        }

        for (int iter = 0; iter < 100; iter++) {
            double mid = 0.5 * (yLo + yHi);
            double g = price(bond, mid).dirtyPrice - targetDirtyPrice;
            if (Math.abs(g) <= priceTol || 0.5 * (yHi - yLo) <= tol) {
                return mid;
            }
            if (g > 0) {
                yLo = mid;
            } else {
                yHi = mid;
            }
        }
        return 0.5 * (yLo + yHi);
    }
}
