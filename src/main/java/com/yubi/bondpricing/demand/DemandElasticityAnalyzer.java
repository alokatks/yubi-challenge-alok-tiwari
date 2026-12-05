package com.yubi.bondpricing.demand;

import com.yubi.bondpricing.domain.InvalidDemandCurveException;
import com.yubi.bondpricing.domain.MathContexts;
import com.yubi.bondpricing.pricing.BigDecimalMath;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Analyzes demand-side price elasticity from an order-book or auction demand ladder.
 *
 * <p>Computes:
 * <ul>
 *   <li>Midpoint arc elasticity between adjacent price-quantity levels</li>
 *   <li>Log-log OLS point elasticity via {@code ln(Q) = alpha + beta * ln(P)}</li>
 *   <li>Classification ({@code ELASTIC}, {@code UNIT_ELASTIC}, {@code INELASTIC})</li>
 *   <li>Revenue-maximizing price point across observed points and interior linear fit (where defined)</li>
 * </ul>
 * Rejects single-point, duplicate-price, non-positive, flat, or non-monotone curves with
 * {@link InvalidDemandCurveException}.</p>
 */
public final class DemandElasticityAnalyzer {

    private static final BigDecimal UNIT_TOL = new BigDecimal("1e-6");
    private static final BigDecimal TWO = BigDecimal.valueOf(2);

    private DemandElasticityAnalyzer() {
    }

    public static DemandElasticityResult analyze(List<DemandPoint> rawPoints) {
        if (rawPoints == null || rawPoints.size() < 2) {
            throw new InvalidDemandCurveException(
                    "Demand curve requires at least 2 points, got " + (rawPoints == null ? 0 : rawPoints.size()));
        }

        List<DemandPoint> points = new ArrayList<>(rawPoints);
        for (DemandPoint pt : points) {
            if (pt == null) {
                throw new InvalidDemandCurveException("Demand curve must not contain null points");
            }
        }
        points.sort(Comparator.comparing(DemandPoint::price));

        // Enforce strictly increasing prices and monotonically non-increasing quantities (not all flat)
        boolean anyStrictDecrease = false;
        for (int i = 1; i < points.size(); i++) {
            DemandPoint prev = points.get(i - 1);
            DemandPoint curr = points.get(i);
            if (curr.price().compareTo(prev.price()) == 0) {
                throw new InvalidDemandCurveException(
                        "Duplicate price level in demand curve: " + curr.price());
            }
            int qCmp = curr.quantity().compareTo(prev.quantity());
            if (qCmp > 0) {
                throw new InvalidDemandCurveException(
                        "Non-monotone demand curve: quantity increased from " + prev.quantity()
                                + " at price " + prev.price() + " to " + curr.quantity() + " at price " + curr.price());
            }
            if (qCmp < 0) {
                anyStrictDecrease = true;
            }
        }
        if (!anyStrictDecrease) {
            throw new InvalidDemandCurveException(
                    "Degenerate demand curve: quantity is completely flat across all prices");
        }

        // 1. Arc elasticities
        List<ArcElasticitySegment> arcs = new ArrayList<>(points.size() - 1);
        for (int i = 0; i < points.size() - 1; i++) {
            DemandPoint p1 = points.get(i);
            DemandPoint p2 = points.get(i + 1);
            BigDecimal dq = p2.quantity().subtract(p1.quantity(), MathContexts.DECIMAL128);
            BigDecimal dp = p2.price().subtract(p1.price(), MathContexts.DECIMAL128);
            BigDecimal qMid = p1.quantity().add(p2.quantity(), MathContexts.DECIMAL128)
                    .divide(TWO, MathContexts.DECIMAL128);
            BigDecimal pMid = p1.price().add(p2.price(), MathContexts.DECIMAL128)
                    .divide(TWO, MathContexts.DECIMAL128);

            BigDecimal pctQ = dq.divide(qMid, MathContexts.DECIMAL128);
            BigDecimal pctP = dp.divide(pMid, MathContexts.DECIMAL128);
            BigDecimal arc = pctQ.divide(pctP, MathContexts.DECIMAL128);
            arcs.add(new ArcElasticitySegment(
                    p1.price(), p2.price(), p1.quantity(), p2.quantity(), arc, classify(arc)));
        }

        // 2. Log-log OLS: ln(Q) = alpha + beta * ln(P)
        int n = points.size();
        BigDecimal nDec = BigDecimal.valueOf(n);
        BigDecimal[] lnP = new BigDecimal[n];
        BigDecimal[] lnQ = new BigDecimal[n];
        BigDecimal sumLnP = BigDecimal.ZERO;
        BigDecimal sumLnQ = BigDecimal.ZERO;

        for (int i = 0; i < n; i++) {
            lnP[i] = BigDecimalMath.ln(points.get(i).price(), MathContexts.DECIMAL128);
            lnQ[i] = BigDecimalMath.ln(points.get(i).quantity(), MathContexts.DECIMAL128);
            sumLnP = sumLnP.add(lnP[i], MathContexts.DECIMAL128);
            sumLnQ = sumLnQ.add(lnQ[i], MathContexts.DECIMAL128);
        }

        BigDecimal meanLnP = sumLnP.divide(nDec, MathContexts.DECIMAL128);
        BigDecimal meanLnQ = sumLnQ.divide(nDec, MathContexts.DECIMAL128);

        BigDecimal sxx = BigDecimal.ZERO;
        BigDecimal sxy = BigDecimal.ZERO;
        BigDecimal syy = BigDecimal.ZERO;
        for (int i = 0; i < n; i++) {
            BigDecimal dx = lnP[i].subtract(meanLnP, MathContexts.DECIMAL128);
            BigDecimal dy = lnQ[i].subtract(meanLnQ, MathContexts.DECIMAL128);
            sxx = sxx.add(dx.multiply(dx, MathContexts.DECIMAL128), MathContexts.DECIMAL128);
            sxy = sxy.add(dx.multiply(dy, MathContexts.DECIMAL128), MathContexts.DECIMAL128);
            syy = syy.add(dy.multiply(dy, MathContexts.DECIMAL128), MathContexts.DECIMAL128);
        }

        if (sxx.compareTo(BigDecimal.ZERO) <= 0) {
            throw new InvalidDemandCurveException("Degenerate price variance in log-log OLS");
        }
        BigDecimal beta = sxy.divide(sxx, MathContexts.DECIMAL128);
        BigDecimal alpha = meanLnQ.subtract(beta.multiply(meanLnP, MathContexts.DECIMAL128), MathContexts.DECIMAL128);
        BigDecimal rSquared = syy.compareTo(BigDecimal.ZERO) == 0
                ? BigDecimal.ONE
                : sxy.multiply(sxy, MathContexts.DECIMAL128)
                        .divide(sxx.multiply(syy, MathContexts.DECIMAL128), MathContexts.DECIMAL128);

        ElasticityClassification classification = classify(beta);

        // 3. Revenue-maximizing price point (observed ladder + linear fit interior optimum)
        BigDecimal bestPrice = points.get(0).price();
        BigDecimal maxRevenue = points.get(0).price().multiply(points.get(0).quantity(), MathContexts.DECIMAL128);
        for (int i = 1; i < n; i++) {
            BigDecimal rev = points.get(i).price().multiply(points.get(i).quantity(), MathContexts.DECIMAL128);
            if (rev.compareTo(maxRevenue) > 0) {
                maxRevenue = rev;
                bestPrice = points.get(i).price();
            }
        }

        BigDecimal linearOptimum = computeLinearFitOptimum(points);
        String note;
        if (linearOptimum != null) {
            note = "Observed ladder peak at P=" + bestPrice.toPlainString()
                    + "; linear OLS Q=a-bP interior revenue optimum at P*=" + linearOptimum.toPlainString();
        } else if (classification == ElasticityClassification.UNIT_ELASTIC) {
            note = "Observed peak at P=" + bestPrice.toPlainString()
                    + "; constant unit elasticity implies approximately flat revenue across observed prices";
        } else {
            note = "Observed ladder peak at P=" + bestPrice.toPlainString()
                    + " (linear interior optimum lies outside observed price range)";
        }

        return new DemandElasticityResult(
                List.copyOf(arcs),
                beta,
                alpha,
                rSquared,
                classification,
                bestPrice,
                maxRevenue,
                linearOptimum,
                note);
    }

    private static BigDecimal computeLinearFitOptimum(List<DemandPoint> points) {
        int n = points.size();
        BigDecimal nDec = BigDecimal.valueOf(n);
        BigDecimal sumP = BigDecimal.ZERO;
        BigDecimal sumQ = BigDecimal.ZERO;
        for (DemandPoint pt : points) {
            sumP = sumP.add(pt.price(), MathContexts.DECIMAL128);
            sumQ = sumQ.add(pt.quantity(), MathContexts.DECIMAL128);
        }
        BigDecimal meanP = sumP.divide(nDec, MathContexts.DECIMAL128);
        BigDecimal meanQ = sumQ.divide(nDec, MathContexts.DECIMAL128);

        BigDecimal spp = BigDecimal.ZERO;
        BigDecimal spq = BigDecimal.ZERO;
        for (DemandPoint pt : points) {
            BigDecimal dp = pt.price().subtract(meanP, MathContexts.DECIMAL128);
            BigDecimal dq = pt.quantity().subtract(meanQ, MathContexts.DECIMAL128);
            spp = spp.add(dp.multiply(dp, MathContexts.DECIMAL128), MathContexts.DECIMAL128);
            spq = spq.add(dp.multiply(dq, MathContexts.DECIMAL128), MathContexts.DECIMAL128);
        }
        if (spp.compareTo(BigDecimal.ZERO) <= 0) {
            return null;
        }
        // Q = a - b*P, where slope = spq/spp < 0 => b = -slope > 0
        BigDecimal b = spq.divide(spp, MathContexts.DECIMAL128).negate();
        if (b.compareTo(BigDecimal.ZERO) <= 0) {
            return null;
        }
        BigDecimal a = meanQ.add(b.multiply(meanP, MathContexts.DECIMAL128), MathContexts.DECIMAL128);
        if (a.compareTo(BigDecimal.ZERO) <= 0) {
            return null;
        }
        BigDecimal pStar = a.divide(TWO.multiply(b, MathContexts.DECIMAL128), MathContexts.DECIMAL128);
        BigDecimal minP = points.get(0).price();
        BigDecimal maxP = points.get(n - 1).price();
        if (pStar.compareTo(minP) >= 0 && pStar.compareTo(maxP) <= 0) {
            return pStar;
        }
        return null;
    }

    public static ElasticityClassification classify(BigDecimal elasticity) {
        BigDecimal absE = elasticity.abs();
        if (absE.subtract(BigDecimal.ONE).abs().compareTo(UNIT_TOL) <= 0) {
            return ElasticityClassification.UNIT_ELASTIC;
        }
        return absE.compareTo(BigDecimal.ONE) > 0
                ? ElasticityClassification.ELASTIC
                : ElasticityClassification.INELASTIC;
    }
}
