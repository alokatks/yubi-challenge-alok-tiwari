package com.yubi.bondpricing.daycount;

import com.yubi.bondpricing.domain.DayCountType;
import com.yubi.bondpricing.domain.MathContexts;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * ACT/360 day-count convention per ISDA 2006 Section 4.16(e): ActualDays(start, end) / 360.
 */
public final class Actual360Convention implements DayCountConvention {

    private static final BigDecimal DENOMINATOR = BigDecimal.valueOf(360L);

    @Override
    public DayCountType type() {
        return DayCountType.ACT_360;
    }

    @Override
    public BigDecimal yearFraction(LocalDate startDate, LocalDate endDate, DayCountContext context) {
        DayCountConvention.validateDateRange(startDate, endDate);
        if (startDate.equals(endDate)) {
            return BigDecimal.ZERO;
        }
        long days = ChronoUnit.DAYS.between(startDate, endDate);
        return BigDecimal.valueOf(days).divide(DENOMINATOR, MathContexts.DECIMAL128);
    }
}
