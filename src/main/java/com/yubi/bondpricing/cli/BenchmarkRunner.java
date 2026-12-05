package com.yubi.bondpricing.cli;

import com.sun.management.OperatingSystemMXBean;
import com.yubi.bondpricing.batch.BatchPricingEngine;
import com.yubi.bondpricing.batch.BatchPricingMode;
import com.yubi.bondpricing.batch.BatchPricingResult;
import com.yubi.bondpricing.domain.*;
import com.yubi.bondpricing.pricing.*;
import com.yubi.bondpricing.schedule.ScheduleGenerator;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

/**
 * Statistical benchmark harness with JVM warm-up, percentile latencies (p50/p95/p99),
 * multi-threaded batch throughput (1/2/4/8 threads), fast-path vs BigDecimal speedup,
 * and yield-solver iteration distribution. Writes real measured results to {@code bench/results.md}.
 */
public final class BenchmarkRunner {

    public static final long BENCH_SEED = 20261205L;
    private static volatile double blackholeDouble = 0.0;
    private static volatile BigDecimal blackholeDecimal = BigDecimal.ZERO;

    private BenchmarkRunner() {
    }

    public static void runFullAndWriteReport(Path outputPath) {
        String report = runBenchmark(10_000, 1_000, true);
        try {
            if (outputPath.getParent() != null) {
                Files.createDirectories(outputPath.getParent());
            }
            Files.writeString(outputPath, report, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new PricingException("Failed to write benchmark report to " + outputPath, ex);
        }
        System.out.println(report);
    }

    public static String runShortSummary() {
        return runBenchmark(2_000, 500, false);
    }

    private static String runBenchmark(int fastBatchSize, int refBatchSize, boolean fullMode) {
        LocalDate settle = LocalDate.of(2025, 4, 15);
        List<TermSheet> dataset = generateDataset(fastBatchSize, BENCH_SEED);
        List<TermSheet> refDataset = dataset.subList(0, Math.min(refBatchSize, dataset.size()));
        List<Yield> scenarios = List.of(
                Yield.ofDecimal("0.025"),
                Yield.ofDecimal("0.045"),
                Yield.ofDecimal("0.060"),
                Yield.ofDecimal("0.080"),
                Yield.ofDecimal("0.110"));

        // Representative 10Y semi-annual bond for single-bond latency percentiles
        TermSheet sampleTs = TermSheet.builder()
                .id("BENCH-10Y-SEMI")
                .faceValue("1000")
                .couponRate("0.06")
                .couponFrequency(CouponFrequency.SEMI_ANNUAL)
                .issueDate(LocalDate.of(2024, 1, 15))
                .maturityDate(LocalDate.of(2034, 1, 15))
                .dayCountConvention(DayCountType.ACT_ACT_ICMA)
                .build();
        Bond sampleBond = ScheduleGenerator.buildBond(sampleTs);
        DiscountSchedule sampleDs = DiscountSchedule.compile(sampleBond, settle);
        FastBondPricer.CompiledBond sampleFast = FastBondPricer.compile(sampleDs);

        // 1. JVM warm-up
        for (int i = 0; i < 2_500; i++) {
            blackholeDouble += FastBondPricer.price(sampleFast, 0.05 + (i % 100) * 1e-4).dirtyPrice();
            if (i < 500) {
                blackholeDecimal = BondPricer.price(sampleDs, Yield.ofDecimal("0.055")).dirtyPrice();
            }
        }

        // 2. Single-bond price latency (p50/p95/p99)
        int refLatencySamples = fullMode ? 2_000 : 400;
        long[] refLatNs = new long[refLatencySamples];
        Yield sampleYield = Yield.ofDecimal("0.0625");
        for (int i = 0; i < refLatencySamples; i++) {
            long t0 = System.nanoTime();
            blackholeDecimal = BondPricer.price(sampleDs, sampleYield).dirtyPrice();
            refLatNs[i] = System.nanoTime() - t0;
        }

        int fastLatencySamples = fullMode ? 50_000 : 10_000;
        long[] fastLatNs = new long[fastLatencySamples];
        for (int i = 0; i < fastLatencySamples; i++) {
            long t0 = System.nanoTime();
            blackholeDouble += FastBondPricer.price(sampleFast, 0.0625).dirtyPrice();
            fastLatNs[i] = System.nanoTime() - t0;
        }

        Percentiles refPct = Percentiles.ofNanos(refLatNs);
        Percentiles fastPct = Percentiles.ofNanos(fastLatNs);

        // 3. Yield-solve latency & iteration-count distribution
        int solveCount = fullMode ? 500 : 150;
        long[] solveLatNs = new long[solveCount];
        Map<Integer, Integer> iterHistogram = new TreeMap<>();
        int newtonCount = 0;
        int brentCount = 0;
        Random rng = new Random(BENCH_SEED + 1);

        // Warm up solver
        for (int i = 0; i < 100; i++) {
            YieldSolveResult w = YieldSolver.solveFromDirtyPrice(sampleDs, new BigDecimal("98.5"),
                    sampleTs.getCouponRate(), SolverConfig.defaults());
            blackholeDecimal = w.yield().getAnnualRate();
        }

        for (int i = 0; i < solveCount; i++) {
            TermSheet ts = dataset.get(i % dataset.size());
            DiscountSchedule ds = DiscountSchedule.compile(ScheduleGenerator.buildBond(ts), settle);
            BigDecimal trueY = BigDecimal.valueOf(-50 + rng.nextInt(1400)).movePointLeft(4);
            BigDecimal targetDirty = BondPricer.price(ds, Yield.ofDecimal(trueY)).dirtyPrice();

            long t0 = System.nanoTime();
            YieldSolveResult solved = YieldSolver.solveFromDirtyPrice(
                    ds, targetDirty, ts.isZeroCoupon() ? new BigDecimal("0.05") : ts.getCouponRate(),
                    SolverConfig.defaults());
            solveLatNs[i] = System.nanoTime() - t0;

            iterHistogram.merge(solved.iterations(), 1, Integer::sum);
            if (solved.method() == YieldSolveResult.SolverMethod.NEWTON_RAPHSON) {
                newtonCount++;
            } else {
                brentCount++;
            }
        }
        Percentiles solvePct = Percentiles.ofNanos(solveLatNs);

        // 4. Batch throughput at 1, 2, 4, 8 threads (precomputed schedules reused across 5 scenarios)
        BatchPricingEngine.PreparedPortfolio fastPortfolio = BatchPricingEngine.prepare(dataset, settle, 4);
        BatchPricingEngine.PreparedPortfolio refPortfolio = BatchPricingEngine.prepare(refDataset, settle, 4);

        // Warm up batch pools
        BatchPricingEngine.pricePrepared(fastPortfolio, scenarios, BatchPricingMode.FAST_DOUBLE, 2);
        BatchPricingEngine.pricePrepared(refPortfolio, scenarios, BatchPricingMode.REFERENCE_BIGDECIMAL, 2);

        int[] threadCounts = {1, 2, 4, 8};
        Map<Integer, Double> fastBondsPerSec = new LinkedHashMap<>();
        Map<Integer, Double> refBondsPerSec = new LinkedHashMap<>();

        long fastTotalValuations = (long) fastPortfolio.size() * scenarios.size();
        long refTotalValuations = (long) refPortfolio.size() * scenarios.size();

        int batchRepeats = fullMode ? 5 : 2;
        for (int threads : threadCounts) {
            long bestFastNs = Long.MAX_VALUE;
            for (int r = 0; r < batchRepeats; r++) {
                long t0 = System.nanoTime();
                BatchPricingResult res = BatchPricingEngine.pricePrepared(
                        fastPortfolio, scenarios, BatchPricingMode.FAST_DOUBLE, threads);
                long dt = System.nanoTime() - t0;
                blackholeDouble += res.results().get(0).scenarios().get(0).dirtyPrice().doubleValue();
                if (dt < bestFastNs) {
                    bestFastNs = dt;
                }
            }
            fastBondsPerSec.put(threads, fastTotalValuations / (bestFastNs / 1e9));

            long t0Ref = System.nanoTime();
            BatchPricingResult refRes = BatchPricingEngine.pricePrepared(
                    refPortfolio, scenarios, BatchPricingMode.REFERENCE_BIGDECIMAL, threads);
            long dtRef = System.nanoTime() - t0Ref;
            blackholeDecimal = refRes.results().get(0).scenarios().get(0).dirtyPrice();
            refBondsPerSec.put(threads, refTotalValuations / (dtRef / 1e9));
        }

        double singleSpeedup = refPct.p50Micros / Math.max(1e-6, fastPct.p50Micros);
        double batchSpeedup4T = fastBondsPerSec.get(4) / Math.max(1e-6, refBondsPerSec.get(4));

        return formatReport(
                fullMode,
                fastBatchSize,
                refBatchSize,
                scenarios.size(),
                refPct,
                fastPct,
                solvePct,
                solveCount,
                newtonCount,
                brentCount,
                iterHistogram,
                fastBondsPerSec,
                refBondsPerSec,
                singleSpeedup,
                batchSpeedup4T);
    }

    private static String formatReport(
            boolean fullMode,
            int fastBatchSize,
            int refBatchSize,
            int scenarioCount,
            Percentiles refPct,
            Percentiles fastPct,
            Percentiles solvePct,
            int solveCount,
            int newtonCount,
            int brentCount,
            Map<Integer, Integer> iterHistogram,
            Map<Integer, Double> fastBondsPerSec,
            Map<Integer, Double> refBondsPerSec,
            double singleSpeedup,
            double batchSpeedup4T) {

        StringBuilder sb = new StringBuilder();
        sb.append("# Benchmark Results").append(fullMode ? "" : " (CLI Short Run)").append("\n\n");
        sb.append("## Environment\n\n");
        sb.append("- **Generated At:** ").append(Instant.now()).append("\n");
        sb.append("- **OS:** ").append(System.getProperty("os.name")).append(" ")
                .append(System.getProperty("os.version")).append(" (").append(System.getProperty("os.arch")).append(")\n");
        sb.append("- **CPU / Cores:** ").append(detectCpuInfo())
                .append(" (availableProcessors=").append(Runtime.getRuntime().availableProcessors()).append(")\n");
        sb.append("- **System RAM:** ").append(detectRamMb()).append(" MB\n");
        sb.append("- **JDK:** ").append(System.getProperty("java.version")).append(" (")
                .append(System.getProperty("java.vm.name")).append(" ").append(System.getProperty("java.vm.version")).append(")\n");
        List<String> jvmArgs = ManagementFactory.getRuntimeMXBean().getInputArguments();
        sb.append("- **JVM Flags:** ").append(jvmArgs.isEmpty() ? "(default)" : String.join(" ", jvmArgs)).append("\n");
        sb.append("- **Dataset & Seed:** seed=`").append(BENCH_SEED).append("`, fastPortfolio=`")
                .append(fastBatchSize).append("` bonds x `").append(scenarioCount).append("` scenarios, refPortfolio=`")
                .append(refBatchSize).append("` bonds x `").append(scenarioCount).append("` scenarios\n\n");

        sb.append("## Single-Bond Latency (Precomputed Schedule)\n\n");
        sb.append("| Path | p50 (us) | p95 (us) | p99 (us) |\n");
        sb.append("|---|---:|---:|---:|\n");
        sb.append(String.format(Locale.US, "| BigDecimal (`DECIMAL128`) Price | %.2f | %.2f | %.2f |%n",
                refPct.p50Micros, refPct.p95Micros, refPct.p99Micros));
        sb.append(String.format(Locale.US, "| Fast (`double[]`) Price | %.3f | %.3f | %.3f |%n",
                fastPct.p50Micros, fastPct.p95Micros, fastPct.p99Micros));
        sb.append(String.format(Locale.US, "| Yield Solve (`BigDecimal` Newton+Brent) | %.2f | %.2f | %.2f |%n%n",
                solvePct.p50Micros, solvePct.p95Micros, solvePct.p99Micros));
        sb.append(String.format(Locale.US, "- **Single-bond p50 Speedup (Fast vs BigDecimal):** %.1fx%n%n", singleSpeedup));

        sb.append("## Batch Throughput (Bond-Valuations / Sec, Schedule Reused)\n\n");
        sb.append("| Threads | Fast Path (`double[]`) bonds/sec | Reference (`BigDecimal`) bonds/sec |\n");
        sb.append("|---:|---:|---:|\n");
        for (Integer t : fastBondsPerSec.keySet()) {
            sb.append(String.format(Locale.US, "| %d | %,.0f | %,.0f |%n",
                    t, fastBondsPerSec.get(t), refBondsPerSec.get(t)));
        }
        sb.append(String.format(Locale.US, "%n- **4-Thread Batch Speedup (Fast vs BigDecimal):** %.1fx%n%n", batchSpeedup4T));

        sb.append("## Yield Solver Iteration Distribution (").append(solveCount).append(" Solves)\n\n");
        sb.append("- **Methods:** Newton-Raphson=").append(newtonCount)
                .append(", Brent Fallback=").append(brentCount).append("\n\n");
        sb.append("| Iterations | Count | Share (%) |\n");
        sb.append("|---:|---:|---:|\n");
        for (Map.Entry<Integer, Integer> e : iterHistogram.entrySet()) {
            double pct = (100.0 * e.getValue()) / solveCount;
            sb.append(String.format(Locale.US, "| %d | %d | %.1f%% |%n", e.getKey(), e.getValue(), pct));
        }
        return sb.toString();
    }

    public static List<TermSheet> generateDataset(int count, long seed) {
        Random rng = new Random(seed);
        CouponFrequency[] freqs = {
                CouponFrequency.ANNUAL,
                CouponFrequency.SEMI_ANNUAL,
                CouponFrequency.QUARTERLY,
                CouponFrequency.MONTHLY,
                CouponFrequency.ZERO
        };
        DayCountType[] dccs = DayCountType.values();
        List<TermSheet> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            CouponFrequency freq = freqs[rng.nextInt(freqs.length)];
            DayCountType dcc = dccs[rng.nextInt(dccs.length)];
            int years = 2 + rng.nextInt(25);
            BigDecimal coupon = freq == CouponFrequency.ZERO
                    ? BigDecimal.ZERO
                    : BigDecimal.valueOf(200 + rng.nextInt(750)).movePointLeft(4);
            list.add(TermSheet.builder()
                    .id("BENCH-" + i)
                    .faceValue("1000")
                    .couponRate(coupon)
                    .couponFrequency(freq)
                    .issueDate(LocalDate.of(2024, 1, 15))
                    .maturityDate(LocalDate.of(2024 + years, 1, 15))
                    .dayCountConvention(dcc)
                    .build());
        }
        return list;
    }

    private static String detectCpuInfo() {
        String envProc = System.getenv("PROCESSOR_IDENTIFIER");
        if (envProc != null && !envProc.isBlank()) {
            return envProc.trim();
        }
        return System.getProperty("os.arch");
    }

    private static long detectRamMb() {
        try {
            var bean = ManagementFactory.getOperatingSystemMXBean();
            if (bean instanceof OperatingSystemMXBean osBean) {
                return osBean.getTotalMemorySize() / (1024L * 1024L);
            }
        } catch (Throwable ignored) {
        }
        return Runtime.getRuntime().maxMemory() / (1024L * 1024L);
    }

    private record Percentiles(double p50Micros, double p95Micros, double p99Micros) {
        static Percentiles ofNanos(long[] values) {
            long[] sorted = Arrays.copyOf(values, values.length);
            Arrays.sort(sorted);
            return new Percentiles(
                    percentile(sorted, 0.50) / 1_000.0,
                    percentile(sorted, 0.95) / 1_000.0,
                    percentile(sorted, 0.99) / 1_000.0);
        }

        private static double percentile(long[] sorted, double q) {
            int idx = (int) Math.min(sorted.length - 1, Math.max(0, Math.ceil(q * sorted.length) - 1));
            return sorted[idx];
        }
    }
}
