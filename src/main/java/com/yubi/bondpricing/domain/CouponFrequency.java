package com.yubi.bondpricing.domain;

/**
 * Coupon payment frequency per year.
 */
public enum CouponFrequency {
    ZERO(0, 0),
    ANNUAL(1, 12),
    SEMI_ANNUAL(2, 6),
    QUARTERLY(4, 3),
    MONTHLY(12, 1);

    private final int periodsPerYear;
    private final int monthsPerPeriod;

    CouponFrequency(int periodsPerYear, int monthsPerPeriod) {
        this.periodsPerYear = periodsPerYear;
        this.monthsPerPeriod = monthsPerPeriod;
    }

    public int periodsPerYear() {
        return periodsPerYear;
    }

    public int monthsPerPeriod() {
        return monthsPerPeriod;
    }

    public boolean isZeroCoupon() {
        return this == ZERO;
    }

    public static CouponFrequency fromPeriodsPerYear(int periodsPerYear) {
        if (periodsPerYear < 0) {
            throw new InvalidTermSheetException("Coupon frequency cannot be negative: " + periodsPerYear);
        }
        for (CouponFrequency freq : values()) {
            if (freq.periodsPerYear == periodsPerYear) {
                return freq;
            }
        }
        throw new InvalidTermSheetException(
                "Unsupported coupon frequency: " + periodsPerYear + " (expected 0, 1, 2, 4, or 12)");
    }
}
