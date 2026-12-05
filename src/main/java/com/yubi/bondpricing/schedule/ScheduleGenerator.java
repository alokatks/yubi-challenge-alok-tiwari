package com.yubi.bondpricing.schedule;

import com.yubi.bondpricing.daycount.DayCountContext;
import com.yubi.bondpricing.daycount.DayCountConvention;
import com.yubi.bondpricing.daycount.DayCountRegistry;
import com.yubi.bondpricing.domain.Bond;
import com.yubi.bondpricing.domain.CashFlow;
import com.yubi.bondpricing.domain.CouponFrequency;
import com.yubi.bondpricing.domain.HolidayCalendar;
import com.yubi.bondpricing.domain.MathContexts;
import com.yubi.bondpricing.domain.TermSheet;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Generates deterministic cash-flow schedules backward from maturity with support for
 * end-of-month (EOM) rolling, short/long front stubs, zero-coupon bonds, and data-driven holiday calendars.
 *
 * <p>Per standard fixed-rate bond convention, accrual start/end dates remain unadjusted so regular
 * periodic coupons stay uniform, while payment dates are adjusted using the term sheet's
 * {@link com.yubi.bondpricing.domain.BusinessDayConvention} and {@link HolidayCalendar}.</p>
 */
public final class ScheduleGenerator {

    private ScheduleGenerator() {
    }

    public static Bond buildBond(TermSheet termSheet) {
        return new Bond(termSheet, generate(termSheet));
    }

    public static List<CashFlow> generate(TermSheet termSheet) {
        Objects.requireNonNull(termSheet, "termSheet must not be null");
        if (termSheet.getCouponFrequency() == CouponFrequency.ZERO) {
            return generateZeroCouponSchedule(termSheet);
        }
        return generatePeriodicSchedule(termSheet);
    }

    private static List<CashFlow> generateZeroCouponSchedule(TermSheet termSheet) {
        LocalDate issue = termSheet.getIssueDate();
        LocalDate maturity = termSheet.getMaturityDate();
        LocalDate paymentDate = termSheet.getHolidayCalendar().adjust(maturity, termSheet.getBusinessDayConvention());
        CashFlow cf = new CashFlow(
                1,
                issue,
                maturity,
                paymentDate,
                BigDecimal.ZERO,
                termSheet.getRedemptionValue(),
                issue,
                maturity);
        return List.of(cf);
    }

    private static List<CashFlow> generatePeriodicSchedule(TermSheet termSheet) {
        CouponFrequency frequency = termSheet.getCouponFrequency();
        int monthsPerPeriod = frequency.monthsPerPeriod();
        LocalDate issueDate = termSheet.getIssueDate();
        LocalDate maturityDate = termSheet.getMaturityDate();
        boolean applyEom = termSheet.isEndOfMonth() && isLastDayOfMonth(maturityDate);
        HolidayCalendar calendar = termSheet.getHolidayCalendar();
        DayCountConvention dayCount = DayCountRegistry.of(termSheet.getDayCountConvention());

        List<LocalDate> reverseDates = new ArrayList<>();
        reverseDates.add(maturityDate);

        LocalDate firstCoupon = termSheet.getFirstCouponDate().orElse(null);
        LocalDate firstPeriodRefStart;
        LocalDate secondPeriodRefStart = null;

        if (firstCoupon == null) {
            int step = 1;
            LocalDate notionalStart;
            while (true) {
                LocalDate candidate = stepBackward(maturityDate, (long) step * monthsPerPeriod, applyEom);
                if (!candidate.isAfter(issueDate)) {
                    notionalStart = candidate;
                    reverseDates.add(issueDate);
                    break;
                }
                reverseDates.add(candidate);
                step++;
            }
            firstPeriodRefStart = notionalStart;
        } else if (firstCoupon.equals(maturityDate)) {
            reverseDates.add(issueDate);
            firstPeriodRefStart = stepBackward(maturityDate, monthsPerPeriod, applyEom);
        } else {
            int step = 1;
            while (true) {
                LocalDate candidate = stepBackward(maturityDate, (long) step * monthsPerPeriod, applyEom);
                if (!candidate.isAfter(firstCoupon)) {
                    secondPeriodRefStart = candidate;
                    reverseDates.add(firstCoupon);
                    break;
                }
                reverseDates.add(candidate);
                step++;
            }
            reverseDates.add(issueDate);
            boolean fcApplyEom = termSheet.isEndOfMonth() && isLastDayOfMonth(firstCoupon);
            firstPeriodRefStart = stepBackward(firstCoupon, monthsPerPeriod, fcApplyEom);
        }

        Collections.reverse(reverseDates);
        int periodCount = reverseDates.size() - 1;
        List<CashFlow> schedule = new ArrayList<>(periodCount);

        for (int i = 0; i < periodCount; i++) {
            LocalDate accrualStart = reverseDates.get(i);
            LocalDate accrualEnd = reverseDates.get(i + 1);
            LocalDate paymentDate = calendar.adjust(accrualEnd, termSheet.getBusinessDayConvention());

            LocalDate refStart;
            if (i == 0) {
                refStart = firstPeriodRefStart;
            } else if (i == 1 && secondPeriodRefStart != null) {
                refStart = secondPeriodRefStart;
            } else {
                refStart = accrualStart;
            }
            LocalDate refEnd = accrualEnd;

            DayCountContext ctx = DayCountContext.of(refStart, refEnd, frequency, maturityDate);
            BigDecimal dcf = dayCount.yearFraction(accrualStart, accrualEnd, ctx);
            BigDecimal coupon = termSheet.getFaceValue()
                    .multiply(termSheet.getCouponRate(), MathContexts.DECIMAL128)
                    .multiply(dcf, MathContexts.DECIMAL128);
            BigDecimal principal = (i == periodCount - 1) ? termSheet.getRedemptionValue() : BigDecimal.ZERO;

            schedule.add(new CashFlow(
                    i + 1,
                    accrualStart,
                    accrualEnd,
                    paymentDate,
                    coupon,
                    principal,
                    refStart,
                    refEnd));
        }
        return schedule;
    }

    private static LocalDate stepBackward(LocalDate anchor, long months, boolean applyEom) {
        LocalDate stepped = anchor.minusMonths(months);
        if (applyEom) {
            return stepped.withDayOfMonth(stepped.lengthOfMonth());
        }
        return stepped;
    }

    private static boolean isLastDayOfMonth(LocalDate date) {
        return date.getDayOfMonth() == date.lengthOfMonth();
    }
}
