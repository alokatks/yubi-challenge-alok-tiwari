package com.yubi.bondpricing.daycount;

import com.yubi.bondpricing.domain.DayCountType;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 30E/360 ISDA day-count convention per ISDA 2006 Section 4.16(h):
 * <ul>
 *   <li>If D1 == 31 or startDate is the last day of February, set D1 = 30.</li>
 *   <li>If D2 == 31 or (endDate is the last day of February and endDate != maturityDate), set D2 = 30.</li>
 * </ul>
 */
public final class ThirtyE360IsdaConvention implements DayCountConvention {

    @Override
    public DayCountType type() {
        return DayCountType.THIRTY_E_360_ISDA;
    }

    @Override
    public BigDecimal yearFraction(LocalDate startDate, LocalDate endDate, DayCountContext context) {
        DayCountConvention.validateDateRange(startDate, endDate);
        if (startDate.equals(endDate)) {
            return BigDecimal.ZERO;
        }
        LocalDate maturity = context != null ? context.maturityDate() : null;

        int d1 = startDate.getDayOfMonth();
        if (d1 == 31 || DayCountConvention.isLastDayOfFebruary(startDate)) {
            d1 = 30;
        }

        int d2 = endDate.getDayOfMonth();
        boolean isMaturityDate = maturity != null && endDate.equals(maturity);
        if (d2 == 31 || (!isMaturityDate && DayCountConvention.isLastDayOfFebruary(endDate))) {
            d2 = 30;
        }

        return DayCountConvention.thirty360Fraction(startDate, d1, endDate, d2);
    }
}
