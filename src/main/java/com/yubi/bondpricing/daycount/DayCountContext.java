package com.yubi.bondpricing.daycount;

import com.yubi.bondpricing.domain.CouponFrequency;

import java.time.LocalDate;

/**
 * Additional schedule context required by conventions such as ACT/ACT ICMA and 30E/360 ISDA.
 */
public record DayCountContext(
        LocalDate referenceStart,
        LocalDate referenceEnd,
        CouponFrequency frequency,
        LocalDate maturityDate
) {
    public static DayCountContext empty() {
        return new DayCountContext(null, null, null, null);
    }

    public static DayCountContext of(
            LocalDate referenceStart,
            LocalDate referenceEnd,
            CouponFrequency frequency,
            LocalDate maturityDate) {
        return new DayCountContext(referenceStart, referenceEnd, frequency, maturityDate);
    }
}
