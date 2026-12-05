package com.yubi.bondpricing.daycount;

import com.yubi.bondpricing.domain.CouponFrequency;
import com.yubi.bondpricing.domain.DayCountType;
import com.yubi.bondpricing.domain.PricingException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class DayCountConventionTest {

    private static void assertClose(String expected, BigDecimal actual) {
        BigDecimal exp = new BigDecimal(expected);
        BigDecimal diff = exp.subtract(actual).abs();
        assertTrue(diff.compareTo(new BigDecimal("1e-12")) <= 0,
                () -> "Expected " + exp + " but got " + actual + " (diff=" + diff + ")");
    }

    @Test
    void allSevenConventionsRegisteredAndHandleZeroLength() {
        LocalDate d = LocalDate.of(2025, 3, 15);
        for (DayCountType type : DayCountType.values()) {
            DayCountConvention conv = DayCountRegistry.of(type);
            assertNotNull(conv);
            assertEquals(BigDecimal.ZERO, conv.yearFraction(d, d));
            assertThrows(PricingException.class, () -> conv.yearFraction(d.plusDays(1), d));
        }
    }

    @Test
    void thirty360UsHandles31stAndFebMonthEnds() {
        DayCountConvention conv = DayCountRegistry.of(DayCountType.THIRTY_360_US);

        // 2023-02-28 (Feb end) to 2023-08-31: D1=30, D2=30 -> 180/360 = 0.5
        assertClose("0.5", conv.yearFraction(LocalDate.of(2023, 2, 28), LocalDate.of(2023, 8, 31)));

        // 2024-02-29 (leap Feb end) to 2024-08-29: D1=30, D2=29 -> 179/360
        assertClose("0.4972222222222222", conv.yearFraction(LocalDate.of(2024, 2, 29), LocalDate.of(2024, 8, 29)));

        // 2024-02-29 to 2025-02-28 (both Feb end): D1=30, D2=30 -> 360/360 = 1.0
        assertClose("1.0", conv.yearFraction(LocalDate.of(2024, 2, 29), LocalDate.of(2025, 2, 28)));

        // 2025-01-31 to 2025-03-31: D1=30, D2=30 -> 60/360
        assertClose("0.1666666666666667", conv.yearFraction(LocalDate.of(2025, 1, 31), LocalDate.of(2025, 3, 31)));

        // 2025-01-30 to 2025-03-31: D1=30, D2=30 -> 60/360
        assertClose("0.1666666666666667", conv.yearFraction(LocalDate.of(2025, 1, 30), LocalDate.of(2025, 3, 31)));

        // 2025-01-29 to 2025-03-31: D1=29, D2=31 (unchanged) -> (60 + 2)/360
        assertClose("0.1722222222222222", conv.yearFraction(LocalDate.of(2025, 1, 29), LocalDate.of(2025, 3, 31)));
    }

    @Test
    void thirtyE360DoesNotAdjustFebEnd() {
        DayCountConvention conv = DayCountRegistry.of(DayCountType.THIRTY_E_360);

        // 2023-02-28 to 2023-08-31: D1=28, D2=30 -> (180 + 2)/360 = 182/360
        assertClose("0.5055555555555556", conv.yearFraction(LocalDate.of(2023, 2, 28), LocalDate.of(2023, 8, 31)));

        // 2025-01-29 to 2025-03-31: D1=29, D2=30 -> 61/360
        assertClose("0.1694444444444444", conv.yearFraction(LocalDate.of(2025, 1, 29), LocalDate.of(2025, 3, 31)));
    }

    @Test
    void thirtyE360IsdaRespectsMaturityDateOnFebEnd() {
        DayCountConvention conv = DayCountRegistry.of(DayCountType.THIRTY_E_360_ISDA);
        LocalDate start = LocalDate.of(2023, 8, 31);
        LocalDate end = LocalDate.of(2024, 2, 29);

        // Not maturity: D1=30, D2=30 -> 180/360 = 0.5
        assertClose("0.5", conv.yearFraction(start, end, DayCountContext.of(null, null, null, LocalDate.of(2026, 2, 28))));

        // At maturity: D1=30, D2=29 -> 179/360
        assertClose("0.4972222222222222", conv.yearFraction(start, end, DayCountContext.of(null, null, null, end)));
    }

    @Test
    void act360AndAct365FixedExactDays() {
        LocalDate start = LocalDate.of(2024, 1, 1);
        LocalDate end = LocalDate.of(2024, 7, 1); // 182 days (2024 is leap year)
        assertClose("0.5055555555555556", DayCountRegistry.of(DayCountType.ACT_360).yearFraction(start, end));
        assertClose("0.4986301369863014", DayCountRegistry.of(DayCountType.ACT_365_FIXED).yearFraction(start, end));
    }

    @Test
    void actActIsdaSplitsAcrossLeapAndNonLeapYears() {
        DayCountConvention conv = DayCountRegistry.of(DayCountType.ACT_ACT_ISDA);
        // 2023-12-31 to 2024-01-02: 1 day in 2023 (/365) + 1 day in 2024 (/366)
        BigDecimal expected = BigDecimal.ONE.divide(BigDecimal.valueOf(365), com.yubi.bondpricing.domain.MathContexts.DECIMAL128)
                .add(BigDecimal.ONE.divide(BigDecimal.valueOf(366), com.yubi.bondpricing.domain.MathContexts.DECIMAL128));
        assertEquals(0, expected.compareTo(conv.yearFraction(LocalDate.of(2023, 12, 31), LocalDate.of(2024, 1, 2))));

        // Full leap year 2024-01-01 to 2025-01-01 == 1.0
        assertClose("1.0", conv.yearFraction(LocalDate.of(2024, 1, 1), LocalDate.of(2025, 1, 1)));
    }

    @Test
    void actActIcmaRegularShortAndLongStubs() {
        DayCountConvention conv = DayCountRegistry.of(DayCountType.ACT_ACT_ICMA);

        // Regular semi-annual period: exact 0.5 regardless of 181/182/184 days
        LocalDate s = LocalDate.of(2024, 1, 15);
        LocalDate e = LocalDate.of(2024, 7, 15);
        assertClose("0.5", conv.yearFraction(s, e, DayCountContext.of(s, e, CouponFrequency.SEMI_ANNUAL, null)));

        // Accrued 45 days in a 182-day semi-annual period: 45 / (2 * 182)
        LocalDate settle = LocalDate.of(2024, 2, 29);
        assertClose("0.1236263736263736",
                conv.yearFraction(s, settle, DayCountContext.of(s, e, CouponFrequency.SEMI_ANNUAL, null)));

        // Long 9-month front stub [2024-01-15, 2024-10-15) with notional [2024-04-15, 2024-10-15)
        // [2024-01-15, 2024-04-15) = 91 days in notional [2023-10-15, 2024-04-15) (183 days)
        // [2024-04-15, 2024-10-15) = 183 days in notional [2024-04-15, 2024-10-15) (183 days)
        // Total = 91/(2*183) + 183/(2*183) = 274/366
        LocalDate stubStart = LocalDate.of(2024, 1, 15);
        LocalDate stubEnd = LocalDate.of(2024, 10, 15);
        LocalDate notionalStart = LocalDate.of(2024, 4, 15);
        assertClose("0.7486338797814208",
                conv.yearFraction(stubStart, stubEnd,
                        DayCountContext.of(notionalStart, stubEnd, CouponFrequency.SEMI_ANNUAL, null)));
    }
}
