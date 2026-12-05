package com.yubi.bondpricing.batch;

import com.yubi.bondpricing.domain.*;
import com.yubi.bondpricing.pricing.MarketDataLoader;
import net.jqwik.api.*;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class BatchPricingEngineTest {

    @Test
    void invariant8ByteIdenticalAcross100RunsAnd1248Threads() {
        HolidayCalendar cal = MarketDataLoader.loadHolidayCalendarCsv(Path.of("data/sample/holidays.csv"));
        List<TermSheet> portfolio = MarketDataLoader.loadTermSheetsJson(Path.of("data/sample/sample_portfolio.json"), cal);
        LocalDate settle = LocalDate.of(2025, 4, 15);
        List<Yield> scenarios = List.of(
                Yield.ofDecimal("-0.005"),
                Yield.ofDecimal("0.0"),
                Yield.ofDecimal("0.045"),
                Yield.ofDecimal("0.065"),
                Yield.ofDecimal("0.110")
        );

        byte[] baselineRef = BatchPricingEngine.priceBatch(
                portfolio, settle, scenarios, BatchPricingMode.REFERENCE_BIGDECIMAL, 1).toCanonicalBytes();
        byte[] baselineFast = BatchPricingEngine.priceBatch(
                portfolio, settle, scenarios, BatchPricingMode.FAST_DOUBLE, 1).toCanonicalBytes();

        int[] threadCounts = {1, 2, 4, 8};
        for (int run = 0; run < 100; run++) {
            int threads = threadCounts[run % threadCounts.length];
            byte[] refBytes = BatchPricingEngine.priceBatch(
                    portfolio, settle, scenarios, BatchPricingMode.REFERENCE_BIGDECIMAL, threads).toCanonicalBytes();
            byte[] fastBytes = BatchPricingEngine.priceBatch(
                    portfolio, settle, scenarios, BatchPricingMode.FAST_DOUBLE, threads).toCanonicalBytes();
            assertArrayEquals(baselineRef, refBytes, "BigDecimal batch diverged on run " + run + " threads=" + threads);
            assertArrayEquals(baselineFast, fastBytes, "Fast batch diverged on run " + run + " threads=" + threads);
        }
    }

    @Test
    void invariant12SharedImmutableObjectsAreThreadSafeAcrossThreads() {
        TermSheet sharedTs = TermSheet.builder()
                .id("SHARED-BOND")
                .faceValue("1000")
                .couponRate("0.06")
                .couponFrequency(CouponFrequency.SEMI_ANNUAL)
                .issueDate(LocalDate.of(2024, 1, 15))
                .maturityDate(LocalDate.of(2034, 1, 15))
                .build();
        List<TermSheet> repeated = new ArrayList<>(64);
        for (int i = 0; i < 64; i++) {
            repeated.add(sharedTs);
        }
        LocalDate settle = LocalDate.of(2025, 4, 15);
        List<Yield> scenarios = List.of(Yield.ofDecimal("0.055"), Yield.ofDecimal("0.075"));

        BatchPricingResult r1 = BatchPricingEngine.priceBatch(repeated, settle, scenarios, BatchPricingMode.REFERENCE_BIGDECIMAL, 1);
        BatchPricingResult r8 = BatchPricingEngine.priceBatch(repeated, settle, scenarios, BatchPricingMode.REFERENCE_BIGDECIMAL, 8);
        assertArrayEquals(r1.toCanonicalBytes(), r8.toCanonicalBytes());
        for (BatchBondResult br : r8.results()) {
            assertEquals(r8.results().get(0), br);
        }
    }

    @Property(tries = 50)
    void invariant8PropertyDeterminismAcrossRandomPortfoliosAndThreadCounts(@ForAll("portfolios") List<TermSheet> portfolio) {
        LocalDate settle = LocalDate.of(2025, 6, 15);
        List<Yield> scenarios = List.of(Yield.ofDecimal("0.03"), Yield.ofDecimal("0.06"), Yield.ofDecimal("0.09"));

        byte[] t1 = BatchPricingEngine.priceBatch(portfolio, settle, scenarios, BatchPricingMode.REFERENCE_BIGDECIMAL, 1)
                .toCanonicalBytes();
        byte[] t2 = BatchPricingEngine.priceBatch(portfolio, settle, scenarios, BatchPricingMode.REFERENCE_BIGDECIMAL, 2)
                .toCanonicalBytes();
        byte[] t8 = BatchPricingEngine.priceBatch(portfolio, settle, scenarios, BatchPricingMode.REFERENCE_BIGDECIMAL, 8)
                .toCanonicalBytes();

        assertTrue(Arrays.equals(t1, t2));
        assertTrue(Arrays.equals(t1, t8));
    }

    @Provide
    Arbitrary<List<TermSheet>> portfolios() {
        return Arbitraries.integers().between(1, 999999).map(seed -> {
            Random rng = new Random(seed);
            int size = 5 + rng.nextInt(12);
            List<TermSheet> list = new ArrayList<>(size);
            CouponFrequency[] freqs = CouponFrequency.values();
            DayCountType[] dccs = DayCountType.values();
            for (int i = 0; i < size; i++) {
                CouponFrequency freq = freqs[rng.nextInt(freqs.length)];
                DayCountType dcc = dccs[rng.nextInt(dccs.length)];
                int yrs = 2 + rng.nextInt(15);
                BigDecimal coupon = freq == CouponFrequency.ZERO
                        ? BigDecimal.ZERO
                        : BigDecimal.valueOf(100 + rng.nextInt(900)).movePointLeft(4);
                list.add(TermSheet.builder()
                        .id("RND-" + i)
                        .faceValue("1000")
                        .couponRate(coupon)
                        .couponFrequency(freq)
                        .issueDate(LocalDate.of(2024, 1, 15))
                        .maturityDate(LocalDate.of(2024 + yrs, 1, 15))
                        .dayCountConvention(dcc)
                        .build());
            }
            return list;
        });
    }
}
