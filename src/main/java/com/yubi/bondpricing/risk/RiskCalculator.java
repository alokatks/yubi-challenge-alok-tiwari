package com.yubi.bondpricing.risk;

import com.yubi.bondpricing.domain.Bond;
import com.yubi.bondpricing.domain.MathContexts;
import com.yubi.bondpricing.domain.PricingException;
import com.yubi.bondpricing.domain.Yield;
import com.yubi.bondpricing.pricing.BigDecimalMath;
import com.yubi.bondpricing.pricing.DiscountSchedule;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Computes Macaulay duration, modified duration, convexity, DV01/PV01,
 * and yield elasticity of price {@code E = (dP/P) / (dy/y) = -D_mod * y}.
 */
public final class RiskCalculator {

    private static final MathContext WORK_MC = new MathContext(42, RoundingMode.HALF_EVEN);
    private static final BigDecimal ONE_BP = new BigDecimal("0.0001");

    private RiskCalculator() {
    }

    public static RiskMetrics calculate(Bond bond, LocalDate settlementDate, Yield yield) {
        DiscountSchedule schedule = DiscountSchedule.compile(bond, settlementDate);
        return calculate(schedule, yield);
    }

    public static RiskMetrics calculate(DiscountSchedule schedule, Yield yield) {
        Objects.requireNonNull(schedule, "schedule must not be null");
        Objects.requireNonNull(yield, "yield must not be null");

        int f = schedule.getCompoundingFrequency();
        BigDecimal fDec = BigDecimal.valueOf(f);
        BigDecimal periodicRate = yield.getAnnualRate().divide(fDec, WORK_MC);
        BigDecimal onePlusR = BigDecimal.ONE.add(periodicRate, WORK_MC);
        if (onePlusR.compareTo(BigDecimal.ZERO) <= 0) {
            throw new PricingException(
                    "Yield " + yield + " makes compounding factor (1 + y/f) <= 0 for frequency " + f);
        }

        BigDecimal invOnePlusR = BigDecimal.ONE.divide(onePlusR, WORK_MC);
        int n = schedule.size();

        BigDecimal dirtySum = BigDecimal.ZERO;
        BigDecimal firstOrderSum = BigDecimal.ZERO;
        BigDecimal secondOrderSum = BigDecimal.ZERO;

        BigDecimal lnOnePlusR = null;
        BigDecimal e0 = schedule.exponent(0);
        if (e0.stripTrailingZeros().scale() > 0) {
            lnOnePlusR = BigDecimalMath.ln(onePlusR, WORK_MC);
        }
        BigDecimal df = lnOnePlusR != null
                ? BigDecimalMath.powWithLn(onePlusR, lnOnePlusR, e0.negate(), WORK_MC)
                : BigDecimalMath.pow(onePlusR, e0.negate(), WORK_MC);
        for (int k = 0; k < n; k++) {
            if (k > 0) {
                BigDecimal delta = schedule.deltaExponent(k);
                if (delta.compareTo(BigDecimal.ONE) == 0) {
                    df = df.multiply(invOnePlusR, WORK_MC);
                } else {
                    if (lnOnePlusR == null && delta.stripTrailingZeros().scale() > 0) {
                        lnOnePlusR = BigDecimalMath.ln(onePlusR, WORK_MC);
                    }
                    BigDecimal stepDf = lnOnePlusR != null
                            ? BigDecimalMath.powWithLn(onePlusR, lnOnePlusR, delta.negate(), WORK_MC)
                            : BigDecimalMath.pow(onePlusR, delta.negate(), WORK_MC);
                    df = df.multiply(stepDf, WORK_MC);
                }
            }
            BigDecimal e = schedule.exponent(k);
            BigDecimal pv = schedule.amount(k).multiply(df, WORK_MC);
            dirtySum = dirtySum.add(pv, WORK_MC);
            firstOrderSum = firstOrderSum.add(e.multiply(pv, WORK_MC), WORK_MC);
            secondOrderSum = secondOrderSum.add(
                    e.multiply(e.add(BigDecimal.ONE, WORK_MC), WORK_MC).multiply(pv, WORK_MC), WORK_MC);
        }

        if (dirtySum.compareTo(BigDecimal.ZERO) <= 0) {
            throw new PricingException("Dirty price must be strictly positive for duration/convexity");
        }

        BigDecimal dirtyPrice = dirtySum.round(MathContexts.DECIMAL128);
        BigDecimal accrued = schedule.getAccruedInterest();
        BigDecimal cleanPrice = dirtyPrice.subtract(accrued);

        // D_mac = (1 / P) * sum((e_k / f) * PV_k)
        BigDecimal macaulay = firstOrderSum.divide(
                dirtySum.multiply(fDec, WORK_MC), MathContexts.DECIMAL128);

        // D_mod = D_mac / (1 + y/f)
        BigDecimal modified = macaulay.divide(onePlusR, MathContexts.DECIMAL128);

        // Convexity = (1 / (P * f^2 * (1+y/f)^2)) * sum(e_k * (e_k + 1) * PV_k)
        BigDecimal fOnePlusRSq = fDec.multiply(onePlusR, WORK_MC).pow(2, WORK_MC);
        BigDecimal convexity = secondOrderSum.divide(
                dirtySum.multiply(fOnePlusRSq, WORK_MC), MathContexts.DECIMAL128);

        // DV01 = D_mod * P * 0.0001 (positive dollar price sensitivity to 1bp yield drop)
        BigDecimal dv01 = modified.multiply(dirtySum, WORK_MC).multiply(ONE_BP, MathContexts.DECIMAL128);

        // Yield elasticity of price: E = (dP/P)/(dy/y) = -D_mod * y
        boolean elasticityDefined = yield.getAnnualRate().compareTo(BigDecimal.ZERO) != 0;
        BigDecimal yieldElasticity = elasticityDefined
                ? modified.negate().multiply(yield.getAnnualRate(), MathContexts.DECIMAL128)
                : BigDecimal.ZERO;

        return new RiskMetrics(
                dirtyPrice,
                cleanPrice,
                accrued,
                macaulay,
                modified,
                convexity,
                dv01,
                yieldElasticity,
                elasticityDefined);
    }
}
