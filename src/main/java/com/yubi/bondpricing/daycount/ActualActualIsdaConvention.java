package com.yubi.bondpricing.daycount;

import com.yubi.bondpricing.domain.DayCountType;
import com.yubi.bondpricing.domain.MathContexts;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.time.temporal.ChronoUnit;

/**
 * ACT/ACT ISDA day-count convention per ISDA 2006 Section 4.16(b):
 * splits [startDate, endDate) by calendar year and sums daysInYearSegment / (366 if leap else 365).
 */
public final class ActualActualIsdaConvention implements DayCountConvention {

    private static final BigDecimal DAYS_365 = BigDecimal.valueOf(365L);
    private static final BigDecimal DAYS_366 = BigDecimal.valueOf(366L);

    @Override
    public DayCountType type() {
        return DayCountType.ACT_ACT_ISDA;
    }

    @Override
    public BigDecimal yearFraction(LocalDate startDate, LocalDate endDate, DayCountContext context) {
        DayCountConvention.validateDateRange(startDate, endDate);
        if (startDate.equals(endDate)) {
            return BigDecimal.ZERO;
        }

        BigDecimal total = BigDecimal.ZERO;
        int startYear = startDate.getYear();
        int endYear = endDate.getYear();

        for (int year = startYear; year <= endYear; year++) {
            LocalDate yearStart = LocalDate.of(year, 1, 1);
            LocalDate nextYearStart = LocalDate.of(year + 1, 1, 1);
            LocalDate segStart = startDate.isAfter(yearStart) ? startDate : yearStart;
            LocalDate segEnd = endDate.isBefore(nextYearStart) ? endDate : nextYearStart;
            if (segEnd.isAfter(segStart)) {
                long days = ChronoUnit.DAYS.between(segStart, segEnd);
                BigDecimal denom = Year.isLeap(year) ? DAYS_366 : DAYS_365;
                total = total.add(BigDecimal.valueOf(days).divide(denom, MathContexts.DECIMAL128), MathContexts.DECIMAL128);
            }
        }
        return total;
    }
}
