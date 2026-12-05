package com.yubi.bondpricing.cli;

import com.yubi.bondpricing.demand.ArcElasticitySegment;
import com.yubi.bondpricing.demand.DemandElasticityAnalyzer;
import com.yubi.bondpricing.demand.DemandElasticityResult;
import com.yubi.bondpricing.demand.DemandPoint;
import com.yubi.bondpricing.domain.*;
import com.yubi.bondpricing.pricing.*;
import com.yubi.bondpricing.risk.RiskCalculator;
import com.yubi.bondpricing.risk.RiskMetrics;
import com.yubi.bondpricing.schedule.ScheduleGenerator;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

/**
 * End-to-end CLI demo runner invoked by {@code make run} ({@code cli} argument).
 * Loads sample data, prints cash-flow schedules, prices, risk metrics, both elasticity modes,
 * curve pricing, and a short benchmark summary, then exits cleanly.
 */
public final class CliRunner {

    private CliRunner() {
    }

    public static void run() {
        Path dataDir = Path.of("data/sample");
        HolidayCalendar calendar = MarketDataLoader.loadHolidayCalendarCsv(dataDir.resolve("holidays.csv"));
        List<TermSheet> portfolio = MarketDataLoader.loadTermSheetsJson(dataDir.resolve("sample_portfolio.json"), calendar);
        YieldCurve curve = MarketDataLoader.loadYieldCurveCsv(dataDir.resolve("yield_curve.csv"));
        List<DemandPoint> demandLadder = MarketDataLoader.loadDemandLadderJson(dataDir.resolve("demand_ladder.json"));

        LocalDate settle = LocalDate.of(2025, 4, 15);
        Yield flatYield = Yield.ofDecimal("0.0600");
        BigDecimal curveSpread = new BigDecimal("0.0075"); // +75 bps

        System.out.println("================================================================================");
        System.out.println("YUBI HIGH-PRECISION BOND PRICING ENGINE - CLI DEMO");
        System.out.println("Settlement Date: " + settle + " | Flat Yield: 6.00% | Curve Spread: +75 bps");
        System.out.println("================================================================================\n");

        // 1. Detailed cash-flow schedule for TEXTBOOK-LONG-STUB-EOM
        TermSheet stubSheet = portfolio.stream()
                .filter(ts -> ts.getId().contains("STUB"))
                .findFirst()
                .orElse(portfolio.get(0));
        Bond stubBond = ScheduleGenerator.buildBond(stubSheet);
        System.out.println("1. Sample Cash-Flow Schedule (" + stubSheet.getId() + ", "
                + stubSheet.getDayCountConvention().label() + ", EOM=" + stubSheet.isEndOfMonth() + ")");
        System.out.printf(Locale.US, "%-4s %-12s %-12s %-12s %12s %12s %12s%n",
                "#", "AccrualStart", "AccrualEnd", "PayDate", "Coupon", "Principal", "Total");
        for (CashFlow cf : stubBond.getCashFlows()) {
            System.out.printf(Locale.US, "%-4d %-12s %-12s %-12s %12.4f %12.4f %12.4f%n",
                    cf.periodIndex(), cf.accrualStart(), cf.accrualEnd(), cf.paymentDate(),
                    cf.couponAmount(), cf.principalAmount(), cf.totalAmount());
        }
        System.out.println();

        // 2. Portfolio Pricing, Risk, Yield Elasticity & Curve+Spread
        System.out.println("2. Sample Portfolio Valuation, Risk, Yield-Solve & Curve+75bps");
        System.out.printf(Locale.US, "%-28s %10s %10s %9s %8s %8s %9s %9s %10s%n",
                "Bond ID", "Clean", "Dirty", "Accrued", "ModDur", "Conv", "DV01", "YldElas", "Curve+75bp");
        for (TermSheet ts : portfolio) {
            Bond bond = ScheduleGenerator.buildBond(ts);
            RiskMetrics rm = RiskCalculator.calculate(bond, settle, flatYield);
            YieldSolveResult solved = YieldSolver.solveFromCleanPrice(
                    bond, settle, rm.cleanPrice(), SolverConfig.defaults());
            PriceResult curvePriced = CurveBondPricer.priceOverCurve(
                    bond, settle, curve, curveSpread, InterpolationMethod.LOG_LINEAR);

            BigDecimal roundTripErr = solved.yield().getAnnualRate().subtract(flatYield.getAnnualRate()).abs();
            if (roundTripErr.compareTo(new BigDecimal("1e-10")) > 0) {
                throw new IllegalStateException("Round-trip yield error exceeded tolerance for " + ts.getId());
            }

            System.out.printf(Locale.US, "%-28s %10.4f %10.4f %9.4f %8.4f %8.2f %9.5f %9.4f %10.4f%n",
                    ts.getId(), rm.cleanPrice(), rm.dirtyPrice(), rm.accruedInterest(),
                    rm.modifiedDuration(), rm.convexity(), rm.dv01(), rm.yieldElasticity(),
                    curvePriced.cleanPrice());
        }
        System.out.println();

        // 3. Demand-Side Price Elasticity (Auction Ladder)
        DemandElasticityResult demandRes = DemandElasticityAnalyzer.analyze(demandLadder);
        System.out.println("3. Demand-Side Price Elasticity (data/sample/demand_ladder.json)");
        System.out.printf(Locale.US,
                "   Point Elasticity (log-log OLS): %.4f [%s], R^2=%.6f%n",
                demandRes.pointElasticity(), demandRes.classification(), demandRes.rSquared());
        System.out.printf(Locale.US,
                "   Revenue-Maximizing Price: %.2f (Observed Max Revenue=%.2f)%n",
                demandRes.revenueMaximizingPrice(), demandRes.maxObservedRevenue());
        System.out.println("   Arc Elasticity Segments:");
        for (ArcElasticitySegment seg : demandRes.arcSegments()) {
            System.out.printf(Locale.US, "     P: [%.2f -> %.2f] Q: [%.0f -> %.0f] => E_arc=%.4f (%s)%n",
                    seg.fromPrice(), seg.toPrice(), seg.fromQuantity(), seg.toQuantity(),
                    seg.arcElasticity(), seg.classification());
        }
        System.out.println();

        // 4. Short Benchmark Summary
        System.out.println("4. Short Performance Benchmark");
        System.out.println(BenchmarkRunner.runShortSummary());
    }
}
