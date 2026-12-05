package com.yubi.bondpricing.pricing;

import com.yubi.bondpricing.domain.MathContexts;
import com.yubi.bondpricing.domain.PricingException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Immutable, sorted tenor-to-rate yield curve supporting {@link InterpolationMethod#LINEAR}
 * and {@link InterpolationMethod#LOG_LINEAR} interpolation with flat boundary extrapolation.
 */
public final class YieldCurve {

    private final List<CurvePoint> points;

    public YieldCurve(List<CurvePoint> points) {
        if (points == null || points.isEmpty()) {
            throw new PricingException("YieldCurve must contain at least one point");
        }
        List<CurvePoint> sorted = new ArrayList<>(points);
        for (CurvePoint pt : sorted) {
            if (pt == null) {
                throw new PricingException("YieldCurve must not contain null points");
            }
        }
        sorted.sort(Comparator.comparing(CurvePoint::tenorYears));
        for (int i = 1; i < sorted.size(); i++) {
            if (sorted.get(i).tenorYears().compareTo(sorted.get(i - 1).tenorYears()) == 0) {
                throw new PricingException("Duplicate tenor in YieldCurve: " + sorted.get(i).tenorYears());
            }
        }
        this.points = List.copyOf(sorted);
    }

    public List<CurvePoint> getPoints() {
        return points;
    }

    public BigDecimal rateAt(BigDecimal tenorYears, InterpolationMethod method) {
        if (tenorYears == null || tenorYears.compareTo(BigDecimal.ZERO) < 0) {
            throw new PricingException("Target tenorYears must be >= 0, got " + tenorYears);
        }
        if (method == null) {
            throw new PricingException("InterpolationMethod must not be null");
        }
        if (points.size() == 1 || tenorYears.compareTo(points.get(0).tenorYears()) <= 0) {
            return points.get(0).rate();
        }
        int last = points.size() - 1;
        if (tenorYears.compareTo(points.get(last).tenorYears()) >= 0) {
            return points.get(last).rate();
        }

        for (int i = 0; i < last; i++) {
            CurvePoint left = points.get(i);
            CurvePoint right = points.get(i + 1);
            int cmpLeft = tenorYears.compareTo(left.tenorYears());
            if (cmpLeft == 0) {
                return left.rate();
            }
            int cmpRight = tenorYears.compareTo(right.tenorYears());
            if (cmpRight == 0) {
                return right.rate();
            }
            if (cmpLeft > 0 && cmpRight < 0) {
                BigDecimal w = tenorYears.subtract(left.tenorYears(), MathContexts.DECIMAL128)
                        .divide(right.tenorYears().subtract(left.tenorYears(), MathContexts.DECIMAL128),
                                MathContexts.DECIMAL128);
                if (method == InterpolationMethod.LINEAR) {
                    return left.rate().add(
                            w.multiply(right.rate().subtract(left.rate(), MathContexts.DECIMAL128), MathContexts.DECIMAL128),
                            MathContexts.DECIMAL128);
                } else {
                    // Log-linear on discount factor DF(t) = exp(-r(t)*t) => r(t)*t is linear in t
                    BigDecimal rtLeft = left.rate().multiply(left.tenorYears(), MathContexts.DECIMAL128);
                    BigDecimal rtRight = right.rate().multiply(right.tenorYears(), MathContexts.DECIMAL128);
                    BigDecimal rt = rtLeft.add(
                            w.multiply(rtRight.subtract(rtLeft, MathContexts.DECIMAL128), MathContexts.DECIMAL128),
                            MathContexts.DECIMAL128);
                    return rt.divide(tenorYears, MathContexts.DECIMAL128);
                }
            }
        }
        return points.get(last).rate();
    }
}
