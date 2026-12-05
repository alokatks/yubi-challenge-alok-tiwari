package com.yubi.bondpricing.pricing;

import com.yubi.bondpricing.domain.Bond;
import com.yubi.bondpricing.domain.MathContexts;
import com.yubi.bondpricing.domain.PricingException;
import com.yubi.bondpricing.domain.Yield;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Deterministic reference bond pricing engine built purely on {@link BigDecimal}
 * with {@link MathContexts#DECIMAL128} and {@link RoundingMode#HALF_EVEN}.
 * Never uses IEEE-754 {@code double} in any arithmetic path.
 */
public final class BondPricer {

    private static final MathContext WORK_MC = new MathContext(42, RoundingMode.HALF_EVEN);

    private BondPricer() {
    }

    public static PriceResult price(Bond bond, LocalDate settlementDate, Yield yield) {
        DiscountSchedule schedule = DiscountSchedule.compile(bond, settlementDate);
        return price(schedule, yield);
    }

    public static PriceResult price(Bond bond, LocalDate settlementDate, Yield yield, int compoundingFrequency) {
        DiscountSchedule schedule = DiscountSchedule.compile(bond, settlementDate, compoundingFrequency);
        return price(schedule, yield);
    }

    public static PriceResult price(DiscountSchedule schedule, Yield yield) {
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
        BigDecimal weightedSum = BigDecimal.ZERO;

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
            BigDecimal pv = schedule.amount(k).multiply(df, WORK_MC);
            dirtySum = dirtySum.add(pv, WORK_MC);
            weightedSum = weightedSum.add(schedule.exponent(k).multiply(pv, WORK_MC), WORK_MC);
        }

        BigDecimal dirtyPrice = dirtySum.round(MathContexts.DECIMAL128);
        BigDecimal accrued = schedule.getAccruedInterest();
        // Exact subtraction ensures clean + accrued == dirty identically without rounding drift.
        BigDecimal cleanPrice = dirtyPrice.subtract(accrued);
        BigDecimal dPriceDYield = weightedSum.negate()
                .divide(fDec.multiply(onePlusR, WORK_MC), MathContexts.DECIMAL128);

        return new PriceResult(
                dirtyPrice,
                cleanPrice,
                accrued,
                dPriceDYield,
                n,
                f);
    }
}
