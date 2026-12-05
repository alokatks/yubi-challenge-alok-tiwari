package com.yubi.bondpricing.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class DomainValidationTest {

    @Test
    void rejectsInvalidTermSheetsWithTypedErrors() {
        LocalDate issue = LocalDate.of(2025, 1, 15);
        LocalDate maturity = LocalDate.of(2030, 1, 15);

        assertThrows(InvalidTermSheetException.class, () ->
                TermSheet.builder().issueDate(issue).maturityDate(issue).build());

        assertThrows(InvalidTermSheetException.class, () ->
                TermSheet.builder().issueDate(maturity).maturityDate(issue).build());

        assertThrows(InvalidTermSheetException.class, () ->
                TermSheet.builder().issueDate(issue).maturityDate(maturity).faceValue("-100").build());

        assertThrows(InvalidTermSheetException.class, () ->
                TermSheet.builder().issueDate(issue).maturityDate(maturity).couponRate("-0.01").build());

        assertThrows(InvalidTermSheetException.class, () ->
                TermSheet.builder().issueDate(issue).maturityDate(maturity).settlementLagDays(-1).build());

        assertThrows(InvalidTermSheetException.class, () ->
                TermSheet.builder().issueDate(issue).maturityDate(maturity).currency("INVALID").build());

        assertThrows(InvalidTermSheetException.class, () ->
                TermSheet.builder()
                        .issueDate(issue)
                        .maturityDate(maturity)
                        .couponFrequency(CouponFrequency.ZERO)
                        .couponRate("0.05")
                        .build());

        assertThrows(InvalidTermSheetException.class, () ->
                TermSheet.builder()
                        .issueDate(issue)
                        .maturityDate(maturity)
                        .firstCouponDate(issue)
                        .build());

        assertThrows(InvalidTermSheetException.class, () ->
                TermSheet.builder()
                        .issueDate(issue)
                        .maturityDate(maturity)
                        .firstCouponDate(maturity.plusDays(1))
                        .build());

        assertThrows(InvalidTermSheetException.class, () -> CouponFrequency.fromPeriodsPerYear(-2));
        assertThrows(InvalidTermSheetException.class, () -> CouponFrequency.fromPeriodsPerYear(3));
    }

    @Test
    void moneyEnforcesCurrencyMatchAndDecimal128Rounding() {
        Money usd1 = Money.of(new BigDecimal("100.125"), "USD");
        Money usd2 = Money.of(new BigDecimal("50.00"), "usd");
        Money inr = Money.of(new BigDecimal("100"), "INR");

        assertEquals(new BigDecimal("150.125"), usd1.add(usd2).getAmount());
        assertEquals(new BigDecimal("100.12"), usd1.roundedToCurrencyScale().getAmount());
        assertThrows(InvalidTermSheetException.class, () -> usd1.add(inr));
    }

    @Test
    void holidayCalendarAdjustsWeekendsAndCustomHolidays() {
        LocalDate holiday = LocalDate.of(2025, 1, 31); // Friday
        HolidayCalendar cal = HolidayCalendar.of(Set.of(holiday));

        assertFalse(cal.isBusinessDay(holiday));
        assertFalse(cal.isBusinessDay(LocalDate.of(2025, 2, 1))); // Saturday
        assertEquals(LocalDate.of(2025, 2, 3), cal.adjust(holiday, BusinessDayConvention.FOLLOWING));
        assertEquals(LocalDate.of(2025, 1, 30), cal.adjust(holiday, BusinessDayConvention.MODIFIED_FOLLOWING));
        assertEquals(LocalDate.of(2025, 1, 30), cal.adjust(holiday, BusinessDayConvention.PRECEDING));
        assertEquals(holiday, cal.adjust(holiday, BusinessDayConvention.NONE));
        assertEquals(LocalDate.of(2025, 2, 4), cal.addBusinessDays(LocalDate.of(2025, 1, 30), 2));
    }

    @Test
    void bondAndCashFlowListAreImmutable() {
        TermSheet ts = TermSheet.builder()
                .id("UST-5Y")
                .faceValue("1000")
                .couponRate("0.045")
                .couponFrequency(CouponFrequency.SEMI_ANNUAL)
                .issueDate(LocalDate.of(2025, 1, 15))
                .maturityDate(LocalDate.of(2030, 1, 15))
                .build();

        assertEquals(new BigDecimal("1000"), ts.getRedemptionValue());

        CashFlow cf = new CashFlow(
                1,
                LocalDate.of(2025, 1, 15),
                LocalDate.of(2025, 7, 15),
                LocalDate.of(2025, 7, 15),
                new BigDecimal("22.50"),
                BigDecimal.ZERO,
                LocalDate.of(2025, 1, 15),
                LocalDate.of(2025, 7, 15));
        Bond bond = new Bond(ts, List.of(cf));

        assertThrows(UnsupportedOperationException.class, () -> bond.getCashFlows().add(cf));
    }
}
