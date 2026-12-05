package com.yubi.bondpricing.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Immutable scheduled cash flow entry.
 * Unadjusted reference period dates (referenceStart, referenceEnd) are retained for ACT/ACT ICMA.
 */
public record CashFlow(
        int periodIndex,
        LocalDate accrualStart,
        LocalDate accrualEnd,
        LocalDate paymentDate,
        BigDecimal couponAmount,
        BigDecimal principalAmount,
        LocalDate referenceStart,
        LocalDate referenceEnd
) {
    public CashFlow {
        if (periodIndex < 1) {
            throw new InvalidTermSheetException("periodIndex must be >= 1, got " + periodIndex);
        }
        Objects.requireNonNull(accrualStart, "accrualStart must not be null");
        Objects.requireNonNull(accrualEnd, "accrualEnd must not be null");
        Objects.requireNonNull(paymentDate, "paymentDate must not be null");
        Objects.requireNonNull(couponAmount, "couponAmount must not be null");
        Objects.requireNonNull(principalAmount, "principalAmount must not be null");
        Objects.requireNonNull(referenceStart, "referenceStart must not be null");
        Objects.requireNonNull(referenceEnd, "referenceEnd must not be null");
        if (!accrualEnd.isAfter(accrualStart)) {
            throw new InvalidTermSheetException("accrualEnd must be after accrualStart");
        }
    }

    public BigDecimal totalAmount() {
        return couponAmount.add(principalAmount, MathContexts.DECIMAL128);
    }
}
