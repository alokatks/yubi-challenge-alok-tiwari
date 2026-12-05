package com.yubi.bondpricing.daycount;

import com.yubi.bondpricing.domain.DayCountType;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 30/360 US (Bond Basis) day-count convention per SIFMA / Standard Securities Calculation Methods
 * and ISDA 2006 Section 4.16(f) with US February end-of-month adjustment:
 * <ul>
 *   <li>If startDate is the last day of February and endDate is the last day of February, set D2 = 30.</li>
 *   <li>If startDate is the last day of February, set D1 = 30.</li>
 *   <li>If D2 == 31 and (D1 == 30 or D1 == 31), set D2 = 30.</li>
 *   <li>If D1 == 31, set D1 = 30.</li>
 * </ul>
 */
public final class Thirty360UsConvention implements DayCountConvention {

    @Override
    public DayCountType type() {
        return DayCountType.THIRTY_360_US;
    }

    @Override
    public BigDecimal yearFraction(LocalDate startDate, LocalDate endDate, DayCountContext context) {
        DayCountConvention.validateDateRange(startDate, endDate);
        if (startDate.equals(endDate)) {
            return BigDecimal.ZERO;
        }
        int d1 = startDate.getDayOfMonth();
        int d2 = endDate.getDayOfMonth();

        boolean startFebEnd = DayCountConvention.isLastDayOfFebruary(startDate);
        boolean endFebEnd = DayCountConvention.isLastDayOfFebruary(endDate);
        if (startFebEnd && endFebEnd) {
            d2 = 30;
        }
        if (startFebEnd) {
            d1 = 30;
        }
        if (d2 == 31 && (d1 == 30 || d1 == 31)) {
            d2 = 30;
        }
        if (d1 == 31) {
            d1 = 30;
        }
        return DayCountConvention.thirty360Fraction(startDate, d1, endDate, d2);
    }
}
