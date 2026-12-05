package com.yubi.bondpricing.batch;

import com.yubi.bondpricing.domain.Bond;
import com.yubi.bondpricing.domain.PricingException;
import com.yubi.bondpricing.domain.TermSheet;
import com.yubi.bondpricing.domain.Yield;
import com.yubi.bondpricing.pricing.BondPricer;
import com.yubi.bondpricing.pricing.DiscountSchedule;
import com.yubi.bondpricing.pricing.FastBondPricer;
import com.yubi.bondpricing.pricing.PriceResult;
import com.yubi.bondpricing.schedule.ScheduleGenerator;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * High-throughput, strictly deterministic batch bond pricing engine.
 *
 * <p>Schedules are generated once per {@link TermSheet}, compiled into an immutable
 * {@link DiscountSchedule} (and {@link FastBondPricer.CompiledBond} when in fast mode),
 * and reused across all yield scenarios. Parallel workers write into disjoint index slots
 * so results are bit-identical regardless of thread count or task completion order.</p>
 */
public final class BatchPricingEngine {

    private BatchPricingEngine() {
    }

    /**
     * Precomputed immutable batch portfolio ready for repeated scenario pricing without rebuilding schedules.
     */
    public static final class PreparedPortfolio {
        private final List<String> bondIds;
        private final List<Integer> cashFlowCounts;
        private final List<DiscountSchedule> schedules;
        private final List<FastBondPricer.CompiledBond> compiledFastBonds;

        private PreparedPortfolio(
                List<String> bondIds,
                List<Integer> cashFlowCounts,
                List<DiscountSchedule> schedules,
                List<FastBondPricer.CompiledBond> compiledFastBonds) {
            this.bondIds = List.copyOf(bondIds);
            this.cashFlowCounts = List.copyOf(cashFlowCounts);
            this.schedules = List.copyOf(schedules);
            this.compiledFastBonds = List.copyOf(compiledFastBonds);
        }

        public int size() {
            return schedules.size();
        }
    }

    public static PreparedPortfolio prepare(List<TermSheet> termSheets, LocalDate settlementDate, int threads) {
        Objects.requireNonNull(termSheets, "termSheets must not be null");
        Objects.requireNonNull(settlementDate, "settlementDate must not be null");
        validateThreads(threads);

        int n = termSheets.size();
        String[] ids = new String[n];
        int[] cfCounts = new int[n];
        DiscountSchedule[] schedules = new DiscountSchedule[n];
        FastBondPricer.CompiledBond[] compiled = new FastBondPricer.CompiledBond[n];

        runIndexRange(n, threads, (start, end) -> {
            for (int i = start; i < end; i++) {
                TermSheet ts = termSheets.get(i);
                Bond bond = ScheduleGenerator.buildBond(ts);
                DiscountSchedule ds = DiscountSchedule.compile(bond, settlementDate);
                ids[i] = ts.getId();
                cfCounts[i] = bond.getCashFlows().size();
                schedules[i] = ds;
                compiled[i] = FastBondPricer.compile(ds);
            }
        });

        List<Integer> countsList = new ArrayList<>(n);
        for (int c : cfCounts) {
            countsList.add(c);
        }
        return new PreparedPortfolio(
                Arrays.asList(ids),
                countsList,
                Arrays.asList(schedules),
                Arrays.asList(compiled));
    }

    public static BatchPricingResult priceBatch(
            List<TermSheet> termSheets,
            LocalDate settlementDate,
            List<Yield> scenarios,
            BatchPricingMode mode,
            int threads) {
        PreparedPortfolio prepared = prepare(termSheets, settlementDate, threads);
        return pricePrepared(prepared, scenarios, mode, threads);
    }

    public static BatchPricingResult pricePrepared(
            PreparedPortfolio portfolio,
            List<Yield> scenarios,
            BatchPricingMode mode,
            int threads) {
        Objects.requireNonNull(portfolio, "portfolio must not be null");
        Objects.requireNonNull(scenarios, "scenarios must not be null");
        Objects.requireNonNull(mode, "mode must not be null");
        validateThreads(threads);
        if (scenarios.isEmpty()) {
            throw new PricingException("Scenarios list must not be empty");
        }

        int n = portfolio.size();
        int m = scenarios.size();
        double[] scenarioDoubles = new double[m];
        for (int j = 0; j < m; j++) {
            scenarioDoubles[j] = scenarios.get(j).getAnnualRate().doubleValue();
        }

        BatchBondResult[] out = new BatchBondResult[n];

        runIndexRange(n, threads, (start, end) -> {
            for (int i = start; i < end; i++) {
                List<ScenarioPrice> pricedScenarios = new ArrayList<>(m);
                if (mode == BatchPricingMode.REFERENCE_BIGDECIMAL) {
                    DiscountSchedule ds = portfolio.schedules.get(i);
                    for (int j = 0; j < m; j++) {
                        Yield y = scenarios.get(j);
                        PriceResult pr = BondPricer.price(ds, y);
                        pricedScenarios.add(new ScenarioPrice(
                                y.getAnnualRate(),
                                pr.dirtyPrice(),
                                pr.cleanPrice(),
                                pr.accruedInterest()));
                    }
                } else {
                    FastBondPricer.CompiledBond cb = portfolio.compiledFastBonds.get(i);
                    for (int j = 0; j < m; j++) {
                        FastBondPricer.FastPrice fp = FastBondPricer.price(cb, scenarioDoubles[j]);
                        pricedScenarios.add(new ScenarioPrice(
                                scenarios.get(j).getAnnualRate(),
                                BigDecimal.valueOf(fp.dirtyPrice()),
                                BigDecimal.valueOf(fp.cleanPrice()),
                                BigDecimal.valueOf(fp.accruedInterest())));
                    }
                }
                out[i] = new BatchBondResult(
                        portfolio.bondIds.get(i),
                        portfolio.cashFlowCounts.get(i),
                        List.copyOf(pricedScenarios));
            }
        });

        return new BatchPricingResult(mode, threads, List.of(out));
    }

    private interface IndexRangeTask {
        void execute(int startInclusive, int endExclusive);
    }

    private static void runIndexRange(int totalItems, int threads, IndexRangeTask task) {
        if (totalItems == 0) {
            return;
        }
        int effectiveThreads = Math.min(threads, totalItems);
        if (effectiveThreads <= 1) {
            task.execute(0, totalItems);
            return;
        }

        ExecutorService pool = Executors.newFixedThreadPool(effectiveThreads);
        try {
            int chunkSize = (totalItems + effectiveThreads - 1) / effectiveThreads;
            List<Callable<Void>> callables = new ArrayList<>(effectiveThreads);
            for (int t = 0; t < effectiveThreads; t++) {
                final int start = t * chunkSize;
                final int end = Math.min(totalItems, start + chunkSize);
                if (start < end) {
                    callables.add(() -> {
                        task.execute(start, end);
                        return null;
                    });
                }
            }
            List<Future<Void>> futures = pool.invokeAll(callables);
            for (Future<Void> f : futures) {
                f.get();
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new PricingException("Batch pricing interrupted", ex);
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof RuntimeException re) {
                throw re;
            }
            throw new PricingException("Batch pricing worker failed", cause);
        } finally {
            pool.shutdownNow();
        }
    }

    private static void validateThreads(int threads) {
        if (threads < 1) {
            throw new PricingException("threads must be >= 1, got " + threads);
        }
    }
}
