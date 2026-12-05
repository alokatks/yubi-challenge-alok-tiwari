package com.yubi.bondpricing.daycount;

import com.yubi.bondpricing.domain.CouponFrequency;
import com.yubi.bondpricing.domain.DayCountType;
import com.yubi.bondpricing.domain.MathContexts;
import com.yubi.bondpricing.domain.PricingException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * ACT/ACT ICMA day-count convention per ICMA Rule 251 and ISDA 2006 Section 4.16(c):
 * <pre>
 *   yearFraction = ActualDays(start, end) / (frequency * ActualDays(refStart, refEnd))
 * </pre>
 * Long stub periods spanning multiple notional periods are partitioned across regular notional
 * periods anchored at {@code referenceEnd} and summed per sub-period.
 */
public final class ActualActualIcmaConvention implements DayCountConvention {

    @Override
    public DayCountType type() {
        return DayCountType.ACT_ACT_ICMA;
    }

    @Override
    public BigDecimal yearFraction(LocalDate startDate, LocalDate endDate, DayCountContext context) {
        DayCountConvention.validateDateRange(startDate, endDate);
        if (startDate.equals(endDate)) {
            return BigDecimal.ZERO;
        }

        CouponFrequency freq = (context != null && context.frequency() != null && !context.frequency().isZeroCoupon())
                ? context.frequency()
                : CouponFrequency.ANNUAL;
        int f = freq.periodsPerYear();
        int months = freq.monthsPerPeriod();

        LocalDate refStart = context != null ? context.referenceStart() : null;
        LocalDate refEnd = context != null ? context.referenceEnd() : null;

        if (refStart != null && refEnd != null) {
            if (!refEnd.isAfter(refStart)) {
                throw new PricingException("ICMA referenceEnd must be after referenceStart");
            }
            if (!startDate.isBefore(refStart) && !endDate.isAfter(refEnd)) {
                return singlePeriodFraction(startDate, endDate, refStart, refEnd, f);
            }
        }

        // Partition [startDate, endDate) using notional periods anchored at refEnd (or endDate).
        LocalDate anchor = refEnd != null ? refEnd : (context != null && context.maturityDate() != null ? context.maturityDate() : endDate);
        while (anchor.isBefore(endDate)) {
            anchor = anchor.plusMonths(months);
        }

        BigDecimal total = BigDecimal.ZERO;
        LocalDate cursorEnd = anchor;
        while (cursorEnd.isAfter(startDate)) {
            LocalDate cursorStart = cursorEnd.minusMonths(months);
            LocalDate subStart = startDate.isAfter(cursorStart) ? startDate : cursorStart;
            LocalDate subEnd = endDate.isBefore(cursorEnd) ? endDate : cursorEnd;
            if (subEnd.isAfter(subStart)) {
                total = total.add(singlePeriodFraction(subStart, subEnd, cursorStart, cursorEnd, f), MathContexts.DECIMAL128);
            }
            cursorEnd = cursorStart;
        }
        return total;
    }

    private static BigDecimal singlePeriodFraction(
            LocalDate subStart, LocalDate subEnd, LocalDate refStart, LocalDate refEnd, int periodsPerYear) {
        long actualDays = ChronoUnit.DAYS.between(subStart, subEnd);
        long refDays = ChronoUnit.DAYS.between(refStart, refEnd);
        BigDecimal numerator = BigDecimal.valueOf(actualDays);
        BigDecimal denominator = BigDecimal.valueOf(periodsPerYear)
                .multiply(BigDecimal.valueOf(refDays), MathContexts.DECIMAL128);
        return numerator.divide(denominator, MathContexts.DECIMAL128);
    }
}
