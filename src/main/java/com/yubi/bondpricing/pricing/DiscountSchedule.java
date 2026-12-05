package com.yubi.bondpricing.pricing;

import com.yubi.bondpricing.daycount.DayCountContext;
import com.yubi.bondpricing.daycount.DayCountConvention;
import com.yubi.bondpricing.daycount.DayCountRegistry;
import com.yubi.bondpricing.domain.Bond;
import com.yubi.bondpricing.domain.CashFlow;
import com.yubi.bondpricing.domain.CouponFrequency;
import com.yubi.bondpricing.domain.MathContexts;
import com.yubi.bondpricing.domain.PricingException;
import com.yubi.bondpricing.domain.TermSheet;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * Precomputed discounting view of a {@link Bond} as of a given {@code settlementDate},
 * shared across reference {@link BigDecimal} pricing, solver, risk, and fast primitive paths.
 */
public final class DiscountSchedule {

    private final int compoundingFrequency;
    private final BigDecimal accruedInterest;
    private final BigDecimal[] amounts;
    private final BigDecimal[] exponents;
    private final BigDecimal[] deltaExponents;

    private DiscountSchedule(
            int compoundingFrequency,
            BigDecimal accruedInterest,
            BigDecimal[] amounts,
            BigDecimal[] exponents,
            BigDecimal[] deltaExponents) {
        this.compoundingFrequency = compoundingFrequency;
        this.accruedInterest = accruedInterest;
        this.amounts = amounts;
        this.exponents = exponents;
        this.deltaExponents = deltaExponents;
    }

    public static DiscountSchedule compile(Bond bond, LocalDate settlementDate) {
        return compile(bond, settlementDate, defaultCompoundingFrequency(bond.getTermSheet()));
    }

    public static DiscountSchedule compile(Bond bond, LocalDate settlementDate, int compoundingFrequency) {
        Objects.requireNonNull(bond, "bond must not be null");
        Objects.requireNonNull(settlementDate, "settlementDate must not be null");
        if (compoundingFrequency <= 0) {
            throw new PricingException("Compounding frequency must be > 0, got " + compoundingFrequency);
        }

        TermSheet ts = bond.getTermSheet();
        if (settlementDate.isBefore(ts.getIssueDate())) {
            throw new PricingException(
                    "settlementDate (" + settlementDate + ") cannot precede issueDate (" + ts.getIssueDate() + ")");
        }
        if (!settlementDate.isBefore(ts.getMaturityDate())) {
            throw new PricingException(
                    "settlementDate (" + settlementDate + ") must be strictly before maturityDate (" + ts.getMaturityDate() + ")");
        }

        List<CashFlow> allFlows = bond.getCashFlows();
        int firstRemainingIdx = -1;
        for (int i = 0; i < allFlows.size(); i++) {
            if (allFlows.get(i).accrualEnd().isAfter(settlementDate)) {
                firstRemainingIdx = i;
                break;
            }
        }
        if (firstRemainingIdx < 0) {
            throw new PricingException("No remaining cash flows after settlementDate " + settlementDate);
        }

        DayCountConvention dcc = DayCountRegistry.of(ts.getDayCountConvention());
        CouponFrequency freq = ts.getCouponFrequency();
        BigDecimal fDec = BigDecimal.valueOf(compoundingFrequency);

        CashFlow firstFlow = allFlows.get(firstRemainingIdx);
        DayCountContext firstCtx = DayCountContext.of(
                firstFlow.referenceStart(), firstFlow.referenceEnd(), freq, ts.getMaturityDate());

        BigDecimal accrued = BigDecimal.ZERO;
        if (!ts.isZeroCoupon() && settlementDate.isAfter(firstFlow.accrualStart())) {
            BigDecimal accruedYearFrac = dcc.yearFraction(firstFlow.accrualStart(), settlementDate, firstCtx);
            accrued = ts.getFaceValue()
                    .multiply(ts.getCouponRate(), MathContexts.DECIMAL128)
                    .multiply(accruedYearFrac, MathContexts.DECIMAL128);
        }

        int m = allFlows.size() - firstRemainingIdx;
        BigDecimal[] amounts = new BigDecimal[m];
        BigDecimal[] exponents = new BigDecimal[m];
        BigDecimal[] deltas = new BigDecimal[m];

        BigDecimal firstPeriodRemFrac = dcc.yearFraction(settlementDate, firstFlow.accrualEnd(), firstCtx);
        BigDecimal e0 = fDec.multiply(firstPeriodRemFrac, MathContexts.DECIMAL128);
        amounts[0] = firstFlow.totalAmount();
        exponents[0] = e0;
        deltas[0] = e0;

        for (int k = 1; k < m; k++) {
            CashFlow cf = allFlows.get(firstRemainingIdx + k);
            DayCountContext ctx = DayCountContext.of(cf.referenceStart(), cf.referenceEnd(), freq, ts.getMaturityDate());
            BigDecimal periodFrac = dcc.yearFraction(cf.accrualStart(), cf.accrualEnd(), ctx);
            BigDecimal delta = fDec.multiply(periodFrac, MathContexts.DECIMAL128);
            amounts[k] = cf.totalAmount();
            deltas[k] = delta;
            exponents[k] = exponents[k - 1].add(delta, MathContexts.DECIMAL128);
        }

        return new DiscountSchedule(compoundingFrequency, accrued, amounts, exponents, deltas);
    }

    public static int defaultCompoundingFrequency(TermSheet ts) {
        return ts.getCouponFrequency() == CouponFrequency.ZERO
                ? 2
                : ts.getCouponFrequency().periodsPerYear();
    }

    public int getCompoundingFrequency() {
        return compoundingFrequency;
    }

    public BigDecimal getAccruedInterest() {
        return accruedInterest;
    }

    public int size() {
        return amounts.length;
    }

    public BigDecimal amount(int index) {
        return amounts[index];
    }

    public BigDecimal exponent(int index) {
        return exponents[index];
    }

    public BigDecimal deltaExponent(int index) {
        return deltaExponents[index];
    }

    public double[] amountsAsDoubles() {
        double[] out = new double[amounts.length];
        for (int i = 0; i < amounts.length; i++) {
            out[i] = amounts[i].doubleValue();
        }
        return out;
    }

    public double[] exponentsAsDoubles() {
        double[] out = new double[exponents.length];
        for (int i = 0; i < exponents.length; i++) {
            out[i] = exponents[i].doubleValue();
        }
        return out;
    }

    public double[] deltaExponentsAsDoubles() {
        double[] out = new double[deltaExponents.length];
        for (int i = 0; i < deltaExponents.length; i++) {
            out[i] = deltaExponents[i].doubleValue();
        }
        return out;
    }
}
