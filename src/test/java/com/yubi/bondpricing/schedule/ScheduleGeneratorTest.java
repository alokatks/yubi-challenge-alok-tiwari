package com.yubi.bondpricing.schedule;

import com.yubi.bondpricing.domain.*;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ScheduleGeneratorTest {

    @Test
    void regularSemiAnnualSchedulePreservesEomAndAdjustsHolidays() {
        LocalDate holiday = LocalDate.of(2026, 2, 27); // Friday
        // 2026-02-28 is Saturday -> Modified Following moves to 2026-02-27, which is also holiday -> moves to 2026-02-26!
        HolidayCalendar cal = HolidayCalendar.of(Set.of(holiday));

        TermSheet ts = TermSheet.builder()
                .faceValue("1000")
                .couponRate("0.06")
                .couponFrequency(CouponFrequency.SEMI_ANNUAL)
                .issueDate(LocalDate.of(2025, 2, 28))
                .maturityDate(LocalDate.of(2027, 2, 28))
                .endOfMonth(true)
                .dayCountConvention(DayCountType.THIRTY_360_US)
                .businessDayConvention(BusinessDayConvention.MODIFIED_FOLLOWING)
                .holidayCalendar(cal)
                .build();

        List<CashFlow> flows = ScheduleGenerator.generate(ts);
        assertEquals(4, flows.size());

        // Check EOM unadjusted dates: 2025-02-28 -> 2025-08-31 -> 2026-02-28 -> 2026-08-31 -> 2027-02-28
        assertEquals(LocalDate.of(2025, 8, 31), flows.get(0).accrualEnd());
        assertEquals(LocalDate.of(2026, 2, 28), flows.get(1).accrualEnd());
        assertEquals(LocalDate.of(2026, 8, 31), flows.get(2).accrualEnd());
        assertEquals(LocalDate.of(2027, 2, 28), flows.get(3).accrualEnd());

        // Payment date checks:
        assertEquals(LocalDate.of(2025, 8, 29), flows.get(0).paymentDate()); // Aug 31 Sun -> ModFol Aug 29 Fri
        assertEquals(LocalDate.of(2026, 2, 26), flows.get(1).paymentDate()); // Feb 28 Sat, Feb 27 holiday -> Feb 26 Thu

        // Sum of undiscounted cash flows == total coupons + redemption (Invariant 6)
        BigDecimal totalCashFlows = flows.stream()
                .map(CashFlow::totalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalCoupons = flows.stream()
                .map(CashFlow::couponAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(0, totalCoupons.add(ts.getRedemptionValue()).compareTo(totalCashFlows));

        // 30/360 US on Feb-28/Aug-31 gives 180/360 + 178/360 + 180/360 + 178/360 = 716/360 years
        BigDecimal expectedTotal = new BigDecimal("1000").add(
                new BigDecimal("60").multiply(new BigDecimal("716"))
                        .divide(new BigDecimal("360"), MathContexts.DECIMAL128));
        assertTrue(expectedTotal.subtract(totalCashFlows).abs().compareTo(new BigDecimal("1e-12")) <= 0);

        // Under ACT/ACT ICMA, every regular EOM semi-annual period is exact 0.5 -> total = 1120
        TermSheet icmaTs = TermSheet.builder()
                .faceValue("1000")
                .couponRate("0.06")
                .couponFrequency(CouponFrequency.SEMI_ANNUAL)
                .issueDate(LocalDate.of(2025, 2, 28))
                .maturityDate(LocalDate.of(2027, 2, 28))
                .endOfMonth(true)
                .dayCountConvention(DayCountType.ACT_ACT_ICMA)
                .build();
        BigDecimal icmaTotal = ScheduleGenerator.generate(icmaTs).stream()
                .map(CashFlow::totalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(0, new BigDecimal("1120").compareTo(icmaTotal));
    }

    @Test
    void shortAndLongFrontStubsGenerateCorrectPeriods() {
        // Short stub: issue 2025-03-01, maturity 2027-01-15, semi-annual -> first coupon 2025-07-15
        TermSheet shortStub = TermSheet.builder()
                .faceValue("100")
                .couponRate("0.05")
                .couponFrequency(CouponFrequency.SEMI_ANNUAL)
                .issueDate(LocalDate.of(2025, 3, 1))
                .maturityDate(LocalDate.of(2027, 1, 15))
                .dayCountConvention(DayCountType.ACT_ACT_ICMA)
                .build();

        List<CashFlow> shortFlows = ScheduleGenerator.generate(shortStub);
        assertEquals(4, shortFlows.size());
        assertEquals(LocalDate.of(2025, 3, 1), shortFlows.get(0).accrualStart());
        assertEquals(LocalDate.of(2025, 7, 15), shortFlows.get(0).accrualEnd());
        assertEquals(LocalDate.of(2025, 1, 15), shortFlows.get(0).referenceStart());

        // Long stub: issue 2024-11-01, firstCoupon 2025-07-15, maturity 2027-01-15
        TermSheet longStub = TermSheet.builder()
                .faceValue("100")
                .couponRate("0.05")
                .couponFrequency(CouponFrequency.SEMI_ANNUAL)
                .issueDate(LocalDate.of(2024, 11, 1))
                .firstCouponDate(LocalDate.of(2025, 7, 15))
                .maturityDate(LocalDate.of(2027, 1, 15))
                .dayCountConvention(DayCountType.ACT_ACT_ICMA)
                .build();

        List<CashFlow> longFlows = ScheduleGenerator.generate(longStub);
        assertEquals(4, longFlows.size());
        assertEquals(LocalDate.of(2024, 11, 1), longFlows.get(0).accrualStart());
        assertEquals(LocalDate.of(2025, 7, 15), longFlows.get(0).accrualEnd());
        // First coupon > regular 2.50 because it covers ~8.5 months
        assertTrue(longFlows.get(0).couponAmount().compareTo(new BigDecimal("2.5")) > 0);
        // Remaining 3 regular periods are exact 2.50
        assertEquals(0, new BigDecimal("2.5").compareTo(longFlows.get(1).couponAmount()));
    }

    @Test
    void zeroCouponProducesSinglePrincipalCashFlow() {
        TermSheet zero = TermSheet.builder()
                .faceValue("100")
                .couponRate("0")
                .couponFrequency(CouponFrequency.ZERO)
                .issueDate(LocalDate.of(2025, 1, 15))
                .maturityDate(LocalDate.of(2030, 1, 15))
                .build();

        List<CashFlow> flows = ScheduleGenerator.generate(zero);
        assertEquals(1, flows.size());
        assertEquals(0, BigDecimal.ZERO.compareTo(flows.get(0).couponAmount()));
        assertEquals(0, new BigDecimal("100").compareTo(flows.get(0).principalAmount()));
    }
}
