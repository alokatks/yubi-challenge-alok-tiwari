package com.yubi.bondpricing.api;

import com.yubi.bondpricing.batch.BatchBondResult;
import com.yubi.bondpricing.batch.BatchPricingMode;
import com.yubi.bondpricing.demand.DemandElasticityResult;
import com.yubi.bondpricing.domain.CashFlow;
import com.yubi.bondpricing.pricing.YieldSolveResult;
import com.yubi.bondpricing.risk.RiskMetrics;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Request and response DTOs for the Bond Pricing Engine REST API.
 */
public final class ApiDtos {

    private ApiDtos() {
    }

    public record PriceRequest(
            @NotNull @Valid TermSheetDto termSheet,
            @NotNull LocalDate settlementDate,
            @NotNull BigDecimal yield
    ) {
    }

    public record YieldRequest(
            @NotNull @Valid TermSheetDto termSheet,
            @NotNull LocalDate settlementDate,
            @NotNull @DecimalMin(value = "0.000001", message = "targetPrice must be > 0") BigDecimal targetPrice,
            Boolean cleanPrice
    ) {
    }

    public record RiskRequest(
            @NotNull @Valid TermSheetDto termSheet,
            @NotNull LocalDate settlementDate,
            @NotNull BigDecimal yield
    ) {
    }

    public record DemandPointDto(
            @NotNull @DecimalMin(value = "0.000001") BigDecimal price,
            @NotNull @DecimalMin(value = "0.000001") BigDecimal quantity
    ) {
    }

    public record ElasticityRequest(
            @Valid List<DemandPointDto> demandCurve,
            @Valid TermSheetDto termSheet,
            LocalDate settlementDate,
            BigDecimal yield
    ) {
    }

    public record BatchRequest(
            @NotEmpty @Valid List<TermSheetDto> termSheets,
            @NotNull LocalDate settlementDate,
            @NotEmpty List<BigDecimal> yields,
            BatchPricingMode mode,
            @Min(1) @Max(64) Integer threads
    ) {
    }

    public record CashFlowDto(
            int periodIndex,
            LocalDate accrualStart,
            LocalDate accrualEnd,
            LocalDate paymentDate,
            BigDecimal couponAmount,
            BigDecimal principalAmount,
            BigDecimal totalAmount
    ) {
        public static CashFlowDto from(CashFlow cf) {
            return new CashFlowDto(
                    cf.periodIndex(),
                    cf.accrualStart(),
                    cf.accrualEnd(),
                    cf.paymentDate(),
                    cf.couponAmount(),
                    cf.principalAmount(),
                    cf.totalAmount());
        }
    }

    public record PriceResponse(
            String bondId,
            BigDecimal dirtyPrice,
            BigDecimal cleanPrice,
            BigDecimal accruedInterest,
            BigDecimal dPriceDYield,
            int remainingCashFlows,
            int compoundingFrequency,
            List<CashFlowDto> schedule
    ) {
    }

    public record YieldResponse(
            String bondId,
            BigDecimal yield,
            int iterations,
            YieldSolveResult.SolverMethod method,
            BigDecimal priceResidual
    ) {
    }

    public record RiskResponse(
            String bondId,
            RiskMetrics metrics,
            List<CashFlowDto> schedule
    ) {
    }

    public record YieldElasticitySummary(
            BigDecimal dirtyPrice,
            BigDecimal modifiedDuration,
            BigDecimal yieldElasticity,
            boolean yieldElasticityDefined
    ) {
    }

    public record ElasticityResponse(
            YieldElasticitySummary yieldElasticity,
            DemandElasticityResult demandElasticity
    ) {
    }

    public record BatchResponse(
            BatchPricingMode mode,
            int threadsUsed,
            int bondCount,
            List<BatchBondResult> results
    ) {
    }

    public record HealthResponse(
            String status,
            String service,
            Instant timestamp
    ) {
    }

    public record ApiErrorResponse(
            int status,
            String errorCode,
            String message,
            Map<String, String> fieldErrors,
            Instant timestamp
    ) {
    }
}
