package com.yubi.bondpricing.domain;

import java.math.MathContext;
import java.math.RoundingMode;

/**
 * Shared numerical precision constants for the reference BigDecimal pricing path.
 * Uses IEEE 754R Decimal128 (34 significant digits) with {@link RoundingMode#HALF_EVEN}.
 */
public final class MathContexts {

    public static final MathContext DECIMAL128 = new MathContext(34, RoundingMode.HALF_EVEN);
    public static final RoundingMode ROUNDING_MODE = RoundingMode.HALF_EVEN;

    private MathContexts() {
    }
}
