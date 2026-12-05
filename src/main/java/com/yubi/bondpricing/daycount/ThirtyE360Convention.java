package com.yubi.bondpricing.daycount;

import com.yubi.bondpricing.domain.DayCountType;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 30E/360 (Eurobond Basis) day-count convention per ISDA 2006 Section 4.16(g) and ICMA Rule 251:
 * <ul>
 *   <li>If D1 == 31, set D1 = 30.</li>
 *   <li>If D2 == 31, set D2 = 30.</li>
 * </ul>
 * February month-end dates are not adjusted to 30.
 */
public final class ThirtyE360Convention implements DayCountConvention {

    @Override
    public DayCountType type() {
        return DayCountType.THIRTY_E_360;
    }

    @Override
    public BigDecimal yearFraction(LocalDate startDate, LocalDate endDate, DayCountContext context) {
        DayCountConvention.validateDateRange(startDate, endDate);
        if (startDate.equals(endDate)) {
            return BigDecimal.ZERO;
        }
        int d1 = startDate.getDayOfMonth() == 31 ? 30 : startDate.getDayOfMonth();
        int d2 = endDate.getDayOfMonth() == 31 ? 30 : endDate.getDayOfMonth();
        return DayCountConvention.thirty360Fraction(startDate, d1, endDate, d2);
    }
}
