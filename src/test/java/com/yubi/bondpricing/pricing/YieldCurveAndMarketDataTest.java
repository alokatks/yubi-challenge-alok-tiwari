package com.yubi.bondpricing.pricing;

import com.yubi.bondpricing.demand.DemandElasticityAnalyzer;
import com.yubi.bondpricing.demand.DemandElasticityResult;
import com.yubi.bondpricing.demand.DemandPoint;
import com.yubi.bondpricing.domain.*;
import com.yubi.bondpricing.schedule.ScheduleGenerator;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class YieldCurveAndMarketDataTest {

    @Test
    void loadsSampleCsvJsonAndValidatesCurveInterpolation() {
        YieldCurve csvCurve = MarketDataLoader.loadYieldCurveCsv(Path.of("data/sample/yield_curve.csv"));
        YieldCurve jsonCurve = MarketDataLoader.loadYieldCurveJson(Path.of("data/sample/yield_curve.json"));

        assertEquals(csvCurve.getPoints().size(), jsonCurve.getPoints().size());
        for (int i = 0; i < csvCurve.getPoints().size(); i++) {
            assertEquals(0, csvCurve.getPoints().get(i).tenorYears().compareTo(jsonCurve.getPoints().get(i).tenorYears()));
            assertEquals(0, csvCurve.getPoints().get(i).rate().compareTo(jsonCurve.getPoints().get(i).rate()));
        }

        // Midpoint between 1Y (0.0465) and 2Y (0.0490): linear = 0.04775
        BigDecimal t15 = new BigDecimal("1.5");
        BigDecimal lin = csvCurve.rateAt(t15, InterpolationMethod.LINEAR);
        assertTrue(lin.subtract(new BigDecimal("0.04775")).abs().compareTo(new BigDecimal("1e-12")) <= 0);

        // Log-linear: r(1.5) = (1*0.0465 + 0.5*(2*0.0490 - 1*0.0465)) / 1.5 = (0.0465 + 0.02575)/1.5 = 0.07225/1.5
        BigDecimal expectedLogLin = new BigDecimal("0.07225").divide(t15, MathContexts.DECIMAL128);
        BigDecimal logLin = csvCurve.rateAt(t15, InterpolationMethod.LOG_LINEAR);
        assertTrue(logLin.subtract(expectedLogLin).abs().compareTo(new BigDecimal("1e-12")) <= 0);

        // Flat extrapolation at bounds
        assertEquals(0, new BigDecimal("0.0425").compareTo(csvCurve.rateAt(new BigDecimal("0.05"), InterpolationMethod.LINEAR)));
        assertEquals(0, new BigDecimal("0.0660").compareTo(csvCurve.rateAt(new BigDecimal("50"), InterpolationMethod.LOG_LINEAR)));
    }

    @Test
    void flatCurveWithZeroSpreadMatchesFlatYieldPricer() {
        YieldCurve flatCurve = new YieldCurve(List.of(
                CurvePoint.of("1", "0.055"),
                CurvePoint.of("10", "0.055")
        ));
        TermSheet ts = TermSheet.builder()
                .faceValue("1000")
                .couponRate("0.06")
                .couponFrequency(CouponFrequency.SEMI_ANNUAL)
                .issueDate(LocalDate.of(2024, 1, 15))
                .maturityDate(LocalDate.of(2030, 1, 15))
                .build();
        Bond bond = ScheduleGenerator.buildBond(ts);
        LocalDate settle = LocalDate.of(2025, 4, 10);

        PriceResult flatPriced = BondPricer.price(bond, settle, Yield.ofDecimal("0.065"));
        PriceResult curvePriced = CurveBondPricer.priceOverCurve(
                bond, settle, flatCurve, new BigDecimal("0.010"), InterpolationMethod.LOG_LINEAR);

        assertTrue(flatPriced.dirtyPrice().subtract(curvePriced.dirtyPrice()).abs()
                .compareTo(new BigDecimal("1e-25")) <= 0);
        assertEquals(0, flatPriced.accruedInterest().compareTo(curvePriced.accruedInterest()));
    }

    @Test
    void loadsSamplePortfolioHolidaysAndDemandLadder() {
        HolidayCalendar cal = MarketDataLoader.loadHolidayCalendarCsv(Path.of("data/sample/holidays.csv"));
        assertFalse(cal.isBusinessDay(LocalDate.of(2025, 8, 15)));

        List<TermSheet> sheets = MarketDataLoader.loadTermSheetsJson(Path.of("data/sample/sample_portfolio.json"), cal);
        assertEquals(8, sheets.size());

        List<DemandPoint> ladder = MarketDataLoader.loadDemandLadderJson(Path.of("data/sample/demand_ladder.json"));
        DemandElasticityResult res = DemandElasticityAnalyzer.analyze(ladder);
        assertTrue(res.pointElasticity().compareTo(BigDecimal.ZERO) < 0);
    }
}
