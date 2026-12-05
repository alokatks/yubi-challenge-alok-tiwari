package com.yubi.bondpricing.pricing;

import com.yubi.bondpricing.domain.Bond;
import com.yubi.bondpricing.domain.MathContexts;
import com.yubi.bondpricing.domain.PricingException;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Prices a bond off a {@link YieldCurve} with an additive spread (spread-over-curve).
 * When the curve is flat at {@code r} and {@code spread == 0}, results match {@link BondPricer}.
 */
public final class CurveBondPricer {

    private static final MathContext WORK_MC = new MathContext(42, RoundingMode.HALF_EVEN);

    private CurveBondPricer() {
    }

    public static PriceResult priceOverCurve(
            Bond bond,
            LocalDate settlementDate,
            YieldCurve curve,
            BigDecimal spread,
            InterpolationMethod method) {
        DiscountSchedule schedule = DiscountSchedule.compile(bond, settlementDate);
        return priceOverCurve(schedule, curve, spread, method);
    }

    public static PriceResult priceOverCurve(
            DiscountSchedule schedule,
            YieldCurve curve,
            BigDecimal spread,
            InterpolationMethod method) {
        Objects.requireNonNull(schedule, "schedule must not be null");
        Objects.requireNonNull(curve, "curve must not be null");
        Objects.requireNonNull(spread, "spread must not be null");
        Objects.requireNonNull(method, "method must not be null");

        int f = schedule.getCompoundingFrequency();
        BigDecimal fDec = BigDecimal.valueOf(f);

        BigDecimal dirtySum = BigDecimal.ZERO;
        BigDecimal weightedSum = BigDecimal.ZERO;

        for (int k = 0; k < schedule.size(); k++) {
            BigDecimal e = schedule.exponent(k);
            BigDecimal tenorYears = e.divide(fDec, MathContexts.DECIMAL128);
            BigDecimal curveRate = curve.rateAt(tenorYears, method);
            BigDecimal totalRate = curveRate.add(spread, WORK_MC);
            BigDecimal onePlusR = BigDecimal.ONE.add(totalRate.divide(fDec, WORK_MC), WORK_MC);
            if (onePlusR.compareTo(BigDecimal.ZERO) <= 0) {
                throw new PricingException(
                        "Curve rate + spread (" + totalRate + ") makes (1 + y/f) <= 0 at tenor " + tenorYears);
            }
            BigDecimal df = BigDecimalMath.pow(onePlusR, e.negate(), WORK_MC);
            BigDecimal pv = schedule.amount(k).multiply(df, WORK_MC);
            dirtySum = dirtySum.add(pv, WORK_MC);
            weightedSum = weightedSum.add(e.multiply(pv, WORK_MC), WORK_MC);
        }

        BigDecimal dirtyPrice = dirtySum.round(MathContexts.DECIMAL128);
        BigDecimal accrued = schedule.getAccruedInterest();
        BigDecimal cleanPrice = dirtyPrice.subtract(accrued);
        // Approximate parallel spread sensitivity dP/ds
        BigDecimal dPds = weightedSum.negate().divide(fDec, MathContexts.DECIMAL128);

        return new PriceResult(dirtyPrice, cleanPrice, accrued, dPds, schedule.size(), f);
    }
}
