package com.yubi.bondpricing.risk;

import com.yubi.bondpricing.demand.DemandElasticityAnalyzer;
import com.yubi.bondpricing.demand.DemandElasticityResult;
import com.yubi.bondpricing.demand.DemandPoint;
import com.yubi.bondpricing.demand.ElasticityClassification;
import com.yubi.bondpricing.domain.*;
import com.yubi.bondpricing.pricing.BondPricer;
import com.yubi.bondpricing.schedule.ScheduleGenerator;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RiskAndElasticityTest {

    @Test
    void invariant10AnalyticRiskMatchesBumpAndRepriceFiniteDifference() {
        TermSheet ts = TermSheet.builder()
                .faceValue("1000")
                .couponRate("0.055")
                .couponFrequency(CouponFrequency.SEMI_ANNUAL)
                .issueDate(LocalDate.of(2024, 1, 15))
                .maturityDate(LocalDate.of(2034, 1, 15))
                .dayCountConvention(DayCountType.ACT_ACT_ICMA)
                .build();
        Bond bond = ScheduleGenerator.buildBond(ts);
        LocalDate settle = LocalDate.of(2025, 4, 10);
        BigDecimal y = new BigDecimal("0.062");
        BigDecimal h = new BigDecimal("0.0001"); // 1 bp

        RiskMetrics risk = RiskCalculator.calculate(bond, settle, Yield.ofDecimal(y));

        BigDecimal p0 = BondPricer.price(bond, settle, Yield.ofDecimal(y)).dirtyPrice();
        BigDecimal pUp = BondPricer.price(bond, settle, Yield.ofDecimal(y.add(h))).dirtyPrice();
        BigDecimal pDn = BondPricer.price(bond, settle, Yield.ofDecimal(y.subtract(h))).dirtyPrice();

        // Central finite difference for Modified Duration = -(P(y+h) - P(y-h)) / (2 * h * P0)
        BigDecimal fdModDur = pDn.subtract(pUp)
                .divide(BigDecimal.valueOf(2).multiply(h).multiply(p0), MathContexts.DECIMAL128);
        assertTrue(risk.modifiedDuration().subtract(fdModDur).abs().compareTo(new BigDecimal("1e-5")) <= 0,
                "ModDur analytic=" + risk.modifiedDuration() + " vs FD=" + fdModDur);

        // Central finite difference for Convexity = (P(y+h) - 2*P0 + P(y-h)) / (h^2 * P0)
        BigDecimal fdConvexity = pUp.subtract(BigDecimal.valueOf(2).multiply(p0)).add(pDn)
                .divide(h.pow(2).multiply(p0), MathContexts.DECIMAL128);
        assertTrue(risk.convexity().subtract(fdConvexity).abs().compareTo(new BigDecimal("1e-2")) <= 0,
                "Convexity analytic=" + risk.convexity() + " vs FD=" + fdConvexity);

        // DV01 vs 1bp central difference (P(y-1bp) - P(y+1bp)) / 2
        BigDecimal fdDv01 = pDn.subtract(pUp).divide(BigDecimal.valueOf(2), MathContexts.DECIMAL128);
        assertTrue(risk.dv01().subtract(fdDv01).abs().compareTo(new BigDecimal("1e-5")) <= 0);

        // Yield elasticity E = -D_mod * y
        BigDecimal expectedElasticity = risk.modifiedDuration().negate().multiply(y, MathContexts.DECIMAL128);
        assertTrue(risk.yieldElasticityDefined());
        assertEquals(0, expectedElasticity.compareTo(risk.yieldElasticity()));

        // Zero yield case
        RiskMetrics zeroYieldRisk = RiskCalculator.calculate(bond, settle, Yield.ofDecimal("0"));
        assertFalse(zeroYieldRisk.yieldElasticityDefined());
        assertEquals(0, BigDecimal.ZERO.compareTo(zeroYieldRisk.yieldElasticity()));
    }

    @Test
    void demandElasticityClassifiesElasticUnitAndInelasticCurves() {
        // Elastic: Q = 1,728,000 * P^(-1.5) (exact integers at P = 64, 100, 144)
        List<DemandPoint> elasticPts = List.of(
                DemandPoint.of("64", "3375"),
                DemandPoint.of("100", "1728"),
                DemandPoint.of("144", "1000")
        );
        DemandElasticityResult elastic = DemandElasticityAnalyzer.analyze(elasticPts);
        assertEquals(ElasticityClassification.ELASTIC, elastic.classification());
        assertTrue(elastic.pointElasticity().subtract(new BigDecimal("-1.5")).abs()
                .compareTo(new BigDecimal("1e-12")) <= 0);
        assertEquals(2, elastic.arcSegments().size());

        // Inelastic: Q = 10,000 * P^(-0.5) (exact integers at P = 100, 400, 625)
        List<DemandPoint> inelasticPts = List.of(
                DemandPoint.of("100", "1000"),
                DemandPoint.of("400", "500"),
                DemandPoint.of("625", "400")
        );
        DemandElasticityResult inelastic = DemandElasticityAnalyzer.analyze(inelasticPts);
        assertEquals(ElasticityClassification.INELASTIC, inelastic.classification());
        assertTrue(inelastic.pointElasticity().subtract(new BigDecimal("-0.5")).abs()
                .compareTo(new BigDecimal("1e-12")) <= 0);

        // Unit elastic: P * Q = 100,000
        List<DemandPoint> unitPts = List.of(
                DemandPoint.of("95", "1052.6315789473684"),
                DemandPoint.of("100", "1000"),
                DemandPoint.of("105", "952.3809523809524")
        );
        DemandElasticityResult unit = DemandElasticityAnalyzer.analyze(unitPts);
        assertEquals(ElasticityClassification.UNIT_ELASTIC, unit.classification());
        assertTrue(unit.pointElasticity().subtract(new BigDecimal("-1.0")).abs()
                .compareTo(new BigDecimal("1e-6")) <= 0);

        // Linear demand Q = 1000 - 5*P => revenue R = 1000*P - 5*P^2 maximized at P* = 100
        List<DemandPoint> linearPts = List.of(
                DemandPoint.of("80", "600"),
                DemandPoint.of("90", "550"),
                DemandPoint.of("100", "500"),
                DemandPoint.of("110", "450"),
                DemandPoint.of("120", "400")
        );
        DemandElasticityResult linear = DemandElasticityAnalyzer.analyze(linearPts);
        assertEquals(0, new BigDecimal("100").compareTo(linear.revenueMaximizingPrice()));
        assertEquals(0, new BigDecimal("50000").compareTo(linear.maxObservedRevenue()));
        assertTrue(linear.linearFitOptimalPrice().subtract(new BigDecimal("100")).abs()
                .compareTo(new BigDecimal("1e-10")) <= 0);
    }

    @Test
    void degenerateDemandCurvesRaiseTypedErrors() {
        assertThrows(InvalidDemandCurveException.class, () -> DemandElasticityAnalyzer.analyze(List.of()));
        assertThrows(InvalidDemandCurveException.class, () ->
                DemandElasticityAnalyzer.analyze(List.of(DemandPoint.of("100", "500"))));
        assertThrows(InvalidDemandCurveException.class, () -> DemandPoint.of("100", "0"));
        assertThrows(InvalidDemandCurveException.class, () -> DemandPoint.of("-5", "100"));

        // Non-monotone (quantity increases with price)
        assertThrows(InvalidDemandCurveException.class, () -> DemandElasticityAnalyzer.analyze(List.of(
                DemandPoint.of("98", "500"),
                DemandPoint.of("100", "600"),
                DemandPoint.of("102", "400"))));

        // Duplicate price
        assertThrows(InvalidDemandCurveException.class, () -> DemandElasticityAnalyzer.analyze(List.of(
                DemandPoint.of("100", "500"),
                DemandPoint.of("100", "400"))));

        // Completely flat
        assertThrows(InvalidDemandCurveException.class, () -> DemandElasticityAnalyzer.analyze(List.of(
                DemandPoint.of("98", "500"),
                DemandPoint.of("100", "500"))));
    }
}
