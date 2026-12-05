package com.yubi.bondpricing.pricing;

import com.yubi.bondpricing.daycount.DayCountRegistry;
import com.yubi.bondpricing.domain.*;
import com.yubi.bondpricing.schedule.ScheduleGenerator;
import net.jqwik.api.*;
import net.jqwik.api.constraints.IntRange;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class BondPricingAndInvariantsTest {

    @Test
    void invariant1ParBondOnCouponDateGivesCleanEqualsFace() {
        LocalDate issue = LocalDate.of(2024, 1, 15);
        LocalDate maturity = LocalDate.of(2034, 1, 15);
        LocalDate settleOnCoupon = LocalDate.of(2026, 7, 15);

        TermSheet ts = TermSheet.builder()
                .faceValue("1000")
                .couponRate("0.065")
                .couponFrequency(CouponFrequency.SEMI_ANNUAL)
                .issueDate(issue)
                .maturityDate(maturity)
                .dayCountConvention(DayCountType.ACT_ACT_ICMA)
                .build();
        Bond bond = ScheduleGenerator.buildBond(ts);

        PriceResult res = BondPricer.price(bond, settleOnCoupon, Yield.ofDecimal("0.065"));
        assertEquals(0, BigDecimal.ZERO.compareTo(res.accruedInterest()));
        assertTrue(res.cleanPrice().subtract(ts.getFaceValue()).abs().compareTo(new BigDecimal("1e-25")) <= 0,
                "Expected clean == face, got " + res.cleanPrice());
        assertEquals(0, res.dirtyPrice().compareTo(res.cleanPrice().add(res.accruedInterest())));
    }

    @Test
    void invariant5ZeroCouponMatchesClosedForm() {
        LocalDate issue = LocalDate.of(2025, 1, 15);
        LocalDate settle = LocalDate.of(2025, 7, 15);
        LocalDate maturity = LocalDate.of(2035, 1, 15);
        BigDecimal redemption = new BigDecimal("1000");
        BigDecimal y = new BigDecimal("0.0525");

        TermSheet ts = TermSheet.builder()
                .faceValue("1000")
                .couponRate("0")
                .couponFrequency(CouponFrequency.ZERO)
                .issueDate(issue)
                .maturityDate(maturity)
                .dayCountConvention(DayCountType.ACT_365_FIXED)
                .redemptionValue(redemption)
                .build();
        Bond bond = ScheduleGenerator.buildBond(ts);

        int f = 2;
        BigDecimal t = DayCountRegistry.of(DayCountType.ACT_365_FIXED).yearFraction(settle, maturity);
        BigDecimal denom = BigDecimalMath.decimal128Pow(
                BigDecimal.ONE.add(y.divide(BigDecimal.valueOf(f), MathContexts.DECIMAL128), MathContexts.DECIMAL128),
                t.multiply(BigDecimal.valueOf(f), MathContexts.DECIMAL128));
        BigDecimal closedForm = redemption.divide(denom, MathContexts.DECIMAL128);

        PriceResult res = BondPricer.price(bond, settle, Yield.ofDecimal(y), f);
        assertEquals(0, BigDecimal.ZERO.compareTo(res.accruedInterest()));
        assertTrue(res.dirtyPrice().subtract(closedForm).abs().compareTo(new BigDecimal("1e-25")) <= 0);
    }

    @Test
    void supportsNegativeZeroYieldsFractionalPeriodsLastPeriodAnd100YearBond() {
        // 100-year bond with mid-period settlement and negative yield
        TermSheet century = TermSheet.builder()
                .faceValue("100")
                .couponRate("0.04")
                .couponFrequency(CouponFrequency.SEMI_ANNUAL)
                .issueDate(LocalDate.of(2020, 1, 15))
                .maturityDate(LocalDate.of(2120, 1, 15))
                .dayCountConvention(DayCountType.ACT_ACT_ICMA)
                .build();
        Bond centuryBond = ScheduleGenerator.buildBond(century);

        LocalDate midPeriodSettle = LocalDate.of(2025, 4, 10);
        PriceResult neg = BondPricer.price(centuryBond, midPeriodSettle, Yield.ofDecimal("-0.005"));
        PriceResult zero = BondPricer.price(centuryBond, midPeriodSettle, Yield.ofDecimal("0.0"));
        assertTrue(neg.dirtyPrice().compareTo(zero.dirtyPrice()) > 0);
        assertTrue(neg.accruedInterest().compareTo(BigDecimal.ZERO) > 0);

        // Zero yield dirty price == sum of remaining cash flows
        BigDecimal remainingSum = centuryBond.getCashFlows().stream()
                .filter(cf -> cf.accrualEnd().isAfter(midPeriodSettle))
                .map(CashFlow::totalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertTrue(zero.dirtyPrice().subtract(remainingSum).abs().compareTo(new BigDecimal("1e-20")) <= 0);

        // Last coupon period round-trip
        LocalDate lastPeriodSettle = LocalDate.of(2119, 10, 1);
        Yield targetYield = Yield.ofDecimal("0.0725");
        PriceResult lastPrice = BondPricer.price(centuryBond, lastPeriodSettle, targetYield);
        YieldSolveResult solved = YieldSolver.solveFromDirtyPrice(
                centuryBond, lastPeriodSettle, lastPrice.dirtyPrice(), SolverConfig.defaults());
        assertTrue(solved.yield().getAnnualRate().subtract(targetYield.getAnnualRate()).abs()
                .compareTo(new BigDecimal("1e-10")) <= 0);
    }

    @Test
    void brentFallbackConvergesAndInvalidTargetRaisesTypedError() {
        TermSheet ts = TermSheet.builder()
                .faceValue("100")
                .couponRate("0.05")
                .couponFrequency(CouponFrequency.SEMI_ANNUAL)
                .issueDate(LocalDate.of(2024, 1, 15))
                .maturityDate(LocalDate.of(2034, 1, 15))
                .build();
        Bond bond = ScheduleGenerator.buildBond(ts);
        LocalDate settle = LocalDate.of(2025, 3, 10);

        Yield trueYield = Yield.ofDecimal("0.22");
        PriceResult p = BondPricer.price(bond, settle, trueYield);

        // Force Brent fallback with maxNewtonSteps = 0
        SolverConfig brentOnly = new SolverConfig(new BigDecimal("1e-12"), 100, 0);
        YieldSolveResult solved = YieldSolver.solveFromCleanPrice(bond, settle, p.cleanPrice(), brentOnly);
        assertEquals(YieldSolveResult.SolverMethod.BRENT_FALLBACK, solved.method());
        assertTrue(solved.yield().getAnnualRate().subtract(trueYield.getAnnualRate()).abs()
                .compareTo(new BigDecimal("1e-10")) <= 0);

        // Negative target price -> ConvergenceException
        assertThrows(ConvergenceException.class, () ->
                YieldSolver.solveFromDirtyPrice(bond, settle, new BigDecimal("-10"), SolverConfig.defaults()));

        // Too few iterations -> ConvergenceException
        SolverConfig tooFew = new SolverConfig(new BigDecimal("1e-12"), 1, 0);
        assertThrows(ConvergenceException.class, () ->
                YieldSolver.solveFromDirtyPrice(bond, settle, new BigDecimal("50"), tooFew));
    }

    @Test
    void invariant9FastPathMatchesBigDecimalWithin1e9Relative() {
        for (DayCountType dcc : DayCountType.values()) {
            TermSheet ts = TermSheet.builder()
                    .faceValue("1000")
                    .couponRate("0.0625")
                    .couponFrequency(CouponFrequency.QUARTERLY)
                    .issueDate(LocalDate.of(2024, 2, 29))
                    .maturityDate(LocalDate.of(2034, 2, 28))
                    .dayCountConvention(dcc)
                    .endOfMonth(true)
                    .build();
            Bond bond = ScheduleGenerator.buildBond(ts);
            LocalDate settle = LocalDate.of(2025, 5, 19);

            double[] testYields = {-0.015, 0.0, 0.035, 0.0625, 0.14};
            FastBondPricer.CompiledBond compiled = FastBondPricer.compile(bond, settle);

            for (double y : testYields) {
                PriceResult ref = BondPricer.price(bond, settle, Yield.ofDecimal(BigDecimal.valueOf(y)));
                FastBondPricer.FastPrice fast = FastBondPricer.price(compiled, y);

                double refDirty = ref.dirtyPrice().doubleValue();
                double relDirtyErr = Math.abs(fast.dirtyPrice() - refDirty) / Math.abs(refDirty);
                assertTrue(relDirtyErr < 1e-9, "Relative error too large for " + dcc + " at y=" + y + ": " + relDirtyErr);

                double refClean = ref.cleanPrice().doubleValue();
                double relCleanErr = Math.abs(fast.cleanPrice() - refClean) / Math.max(1.0, Math.abs(refClean));
                assertTrue(relCleanErr < 1e-9);
            }
        }
    }

    @Property(tries = 10_000)
    void invariant2And3RoundTripYieldAndDirtyEqualsCleanPlusAccrued(
            @ForAll("validBonds") Bond bond,
            @ForAll @IntRange(min = 0, max = 95) int settlePctOfLife,
            @ForAll @IntRange(min = -200, max = 1800) int yieldBps) {

        TermSheet ts = bond.getTermSheet();
        long totalDays = java.time.temporal.ChronoUnit.DAYS.between(ts.getIssueDate(), ts.getMaturityDate());
        long offsetDays = Math.min(totalDays - 1, (totalDays * settlePctOfLife) / 100);
        LocalDate settle = ts.getIssueDate().plusDays(offsetDays);

        BigDecimal y = BigDecimal.valueOf(yieldBps).movePointLeft(4);
        DiscountSchedule ds = DiscountSchedule.compile(bond, settle);
        PriceResult priced = BondPricer.price(ds, Yield.ofDecimal(y));

        // Invariant 3: dirty == clean + accrued
        assertEquals(0, priced.dirtyPrice().compareTo(priced.cleanPrice().add(priced.accruedInterest())));
        assertTrue(priced.dirtyPrice().compareTo(BigDecimal.ZERO) > 0);

        // Invariant 2: yield(price(y)) == y within 1e-10
        YieldSolveResult solved = YieldSolver.solveFromDirtyPrice(
                ds, priced.dirtyPrice(), ts.isZeroCoupon() ? new BigDecimal("0.05") : ts.getCouponRate(),
                SolverConfig.defaults());
        BigDecimal diff = solved.yield().getAnnualRate().subtract(y).abs();
        assertTrue(diff.compareTo(new BigDecimal("1e-10")) <= 0,
                () -> "Round-trip diff " + diff + " for bond " + ts.getId() + " y=" + y);
    }

    @Property(tries = 500)
    void invariant4PriceStrictlyDecreasesAsYieldIncreases(
            @ForAll("validBonds") Bond bond,
            @ForAll @IntRange(min = -200, max = 1000) int y1Bps,
            @ForAll @IntRange(min = 1, max = 500) int deltaBps) {

        TermSheet ts = bond.getTermSheet();
        LocalDate settle = ts.getIssueDate().plusDays(15);
        if (!settle.isBefore(ts.getMaturityDate())) {
            settle = ts.getIssueDate();
        }
        BigDecimal y1 = BigDecimal.valueOf(y1Bps).movePointLeft(4);
        BigDecimal y2 = BigDecimal.valueOf(y1Bps + deltaBps).movePointLeft(4);

        DiscountSchedule ds = DiscountSchedule.compile(bond, settle);
        PriceResult p1 = BondPricer.price(ds, Yield.ofDecimal(y1));
        PriceResult p2 = BondPricer.price(ds, Yield.ofDecimal(y2));
        assertTrue(p1.dirtyPrice().compareTo(p2.dirtyPrice()) > 0);
        assertTrue(p1.cleanPrice().compareTo(p2.cleanPrice()) > 0);
    }

    @Provide
    Arbitrary<Bond> validBonds() {
        Arbitrary<CouponFrequency> freqs = Arbitraries.of(CouponFrequency.values());
        Arbitrary<DayCountType> dccs = Arbitraries.of(DayCountType.values());
        Arbitrary<Integer> years = Arbitraries.integers().between(1, 20);
        Arbitrary<Integer> couponBps = Arbitraries.integers().between(0, 1200);
        Arbitrary<Integer> face = Arbitraries.of(100, 1000);
        Arbitrary<Boolean> eom = Arbitraries.of(true, false);

        return Combinators.combine(freqs, dccs, years, couponBps, face, eom).as((freq, dcc, yrs, cpBps, fv, isEom) -> {
            BigDecimal coupon = freq == CouponFrequency.ZERO
                    ? BigDecimal.ZERO
                    : BigDecimal.valueOf(cpBps).movePointLeft(4);
            TermSheet ts = TermSheet.builder()
                    .id("PROP-" + freq + "-" + dcc)
                    .faceValue(BigDecimal.valueOf(fv))
                    .couponRate(coupon)
                    .couponFrequency(freq)
                    .issueDate(LocalDate.of(2024, 1, 15))
                    .maturityDate(LocalDate.of(2024 + yrs, 1, 15))
                    .dayCountConvention(dcc)
                    .endOfMonth(isEom)
                    .build();
            return ScheduleGenerator.buildBond(ts);
        });
    }
}
