package com.yubi.bondpricing.api;

import com.yubi.bondpricing.batch.BatchPricingEngine;
import com.yubi.bondpricing.batch.BatchPricingMode;
import com.yubi.bondpricing.batch.BatchPricingResult;
import com.yubi.bondpricing.demand.DemandElasticityAnalyzer;
import com.yubi.bondpricing.demand.DemandElasticityResult;
import com.yubi.bondpricing.demand.DemandPoint;
import com.yubi.bondpricing.domain.Bond;
import com.yubi.bondpricing.domain.InvalidDemandCurveException;
import com.yubi.bondpricing.domain.TermSheet;
import com.yubi.bondpricing.domain.Yield;
import com.yubi.bondpricing.pricing.BondPricer;
import com.yubi.bondpricing.pricing.PriceResult;
import com.yubi.bondpricing.pricing.SolverConfig;
import com.yubi.bondpricing.pricing.YieldSolveResult;
import com.yubi.bondpricing.pricing.YieldSolver;
import com.yubi.bondpricing.risk.RiskCalculator;
import com.yubi.bondpricing.risk.RiskMetrics;
import com.yubi.bondpricing.schedule.ScheduleGenerator;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

/**
 * Thin REST layer exposing bond pricing, yield solving, risk analytics, elasticity, and batch endpoints.
 */
@RestController
public class BondPricingController {

    @GetMapping("/health")
    public ApiDtos.HealthResponse health() {
        return new ApiDtos.HealthResponse("UP", "yubi-bond-pricing-engine", Instant.now());
    }

    @PostMapping("/price")
    public ApiDtos.PriceResponse price(@Valid @RequestBody ApiDtos.PriceRequest request) {
        TermSheet ts = request.termSheet().toDomain();
        Bond bond = ScheduleGenerator.buildBond(ts);
        PriceResult res = BondPricer.price(bond, request.settlementDate(), Yield.ofDecimal(request.yield()));
        List<ApiDtos.CashFlowDto> schedule = bond.getCashFlows().stream()
                .map(ApiDtos.CashFlowDto::from)
                .toList();
        return new ApiDtos.PriceResponse(
                ts.getId(),
                res.dirtyPrice(),
                res.cleanPrice(),
                res.accruedInterest(),
                res.dPriceDYield(),
                res.remainingCashFlows(),
                res.compoundingFrequency(),
                schedule);
    }

    @PostMapping("/yield")
    public ApiDtos.YieldResponse solveYield(@Valid @RequestBody ApiDtos.YieldRequest request) {
        TermSheet ts = request.termSheet().toDomain();
        Bond bond = ScheduleGenerator.buildBond(ts);
        boolean isClean = request.cleanPrice() == null || request.cleanPrice();
        YieldSolveResult solved = isClean
                ? YieldSolver.solveFromCleanPrice(bond, request.settlementDate(), request.targetPrice(), SolverConfig.defaults())
                : YieldSolver.solveFromDirtyPrice(bond, request.settlementDate(), request.targetPrice(), SolverConfig.defaults());
        return new ApiDtos.YieldResponse(
                ts.getId(),
                solved.yield().getAnnualRate(),
                solved.iterations(),
                solved.method(),
                solved.priceResidual());
    }

    @PostMapping("/risk")
    public ApiDtos.RiskResponse risk(@Valid @RequestBody ApiDtos.RiskRequest request) {
        TermSheet ts = request.termSheet().toDomain();
        Bond bond = ScheduleGenerator.buildBond(ts);
        RiskMetrics metrics = RiskCalculator.calculate(bond, request.settlementDate(), Yield.ofDecimal(request.yield()));
        List<ApiDtos.CashFlowDto> schedule = bond.getCashFlows().stream()
                .map(ApiDtos.CashFlowDto::from)
                .toList();
        return new ApiDtos.RiskResponse(ts.getId(), metrics, schedule);
    }

    @PostMapping("/elasticity")
    public ApiDtos.ElasticityResponse elasticity(@Valid @RequestBody ApiDtos.ElasticityRequest request) {
        boolean hasDemand = request.demandCurve() != null && !request.demandCurve().isEmpty();
        boolean hasBond = request.termSheet() != null && request.settlementDate() != null && request.yield() != null;
        if (!hasDemand && !hasBond) {
            throw new InvalidDemandCurveException(
                    "Provide demandCurve points and/or (termSheet, settlementDate, yield) to compute elasticity");
        }

        ApiDtos.YieldElasticitySummary yieldSummary = null;
        if (hasBond) {
            Bond bond = ScheduleGenerator.buildBond(request.termSheet().toDomain());
            RiskMetrics metrics = RiskCalculator.calculate(bond, request.settlementDate(), Yield.ofDecimal(request.yield()));
            yieldSummary = new ApiDtos.YieldElasticitySummary(
                    metrics.dirtyPrice(),
                    metrics.modifiedDuration(),
                    metrics.yieldElasticity(),
                    metrics.yieldElasticityDefined());
        }

        DemandElasticityResult demandResult = null;
        if (hasDemand) {
            List<DemandPoint> pts = request.demandCurve().stream()
                    .map(p -> new DemandPoint(p.price(), p.quantity()))
                    .toList();
            demandResult = DemandElasticityAnalyzer.analyze(pts);
        }

        return new ApiDtos.ElasticityResponse(yieldSummary, demandResult);
    }

    @PostMapping("/batch")
    public ApiDtos.BatchResponse batch(@Valid @RequestBody ApiDtos.BatchRequest request) {
        List<TermSheet> sheets = request.termSheets().stream().map(TermSheetDto::toDomain).toList();
        List<Yield> yields = request.yields().stream().map(Yield::ofDecimal).toList();
        BatchPricingMode mode = request.mode() != null ? request.mode() : BatchPricingMode.REFERENCE_BIGDECIMAL;
        int threads = request.threads() != null ? request.threads() : Math.min(4, Runtime.getRuntime().availableProcessors());
        BatchPricingResult res = BatchPricingEngine.priceBatch(sheets, request.settlementDate(), yields, mode, threads);
        return new ApiDtos.BatchResponse(res.mode(), res.threadsUsed(), res.results().size(), res.results());
    }
}
