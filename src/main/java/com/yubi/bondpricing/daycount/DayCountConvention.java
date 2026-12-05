package com.yubi.bondpricing.daycount;

import com.yubi.bondpricing.domain.DayCountType;
import com.yubi.bondpricing.domain.MathContexts;
import com.yubi.bondpricing.domain.PricingException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Month;
import java.util.Objects;

/**
 * Strategy interface for computing exact year fractions between two dates under a day-count convention.
 */
public interface DayCountConvention {

    DayCountType type();

    BigDecimal yearFraction(LocalDate startDate, LocalDate endDate, DayCountContext context);

    default BigDecimal yearFraction(LocalDate startDate, LocalDate endDate) {
        return yearFraction(startDate, endDate, DayCountContext.empty());
    }

    static void validateDateRange(LocalDate startDate, LocalDate endDate) {
        Objects.requireNonNull(startDate, "startDate must not be null");
        Objects.requireNonNull(endDate, "endDate must not be null");
        if (endDate.isBefore(startDate)) {
            throw new PricingException(
                    "Day-count endDate (" + endDate + ") cannot precede startDate (" + startDate + ")");
        }
    }

    static boolean isLastDayOfFebruary(LocalDate date) {
        return date.getMonth() == Month.FEBRUARY && date.getDayOfMonth() == date.lengthOfMonth();
    }

    static BigDecimal thirty360Fraction(LocalDate start, int d1, LocalDate end, int d2) {
        long days = 360L * (end.getYear() - start.getYear())
                + 30L * (end.getMonthValue() - start.getMonthValue())
                + (d2 - d1);
        return BigDecimal.valueOf(days).divide(BigDecimal.valueOf(360L), MathContexts.DECIMAL128);
    }
}
