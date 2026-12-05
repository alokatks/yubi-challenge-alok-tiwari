package com.yubi.bondpricing.api;

import com.yubi.bondpricing.domain.*;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Validated REST DTO representing a bond term sheet.
 */
public record TermSheetDto(
        String id,
        @NotNull @DecimalMin(value = "0.000001", message = "faceValue must be > 0") BigDecimal faceValue,
        @NotNull @DecimalMin(value = "0", message = "couponRate must be >= 0") BigDecimal couponRate,
        @NotNull CouponFrequency couponFrequency,
        @NotNull LocalDate issueDate,
        LocalDate firstCouponDate,
        @NotNull LocalDate maturityDate,
        @NotNull DayCountType dayCountConvention,
        @NotNull BusinessDayConvention businessDayConvention,
        List<LocalDate> holidays,
        boolean endOfMonth,
        BigDecimal redemptionValue,
        @Min(0) Integer settlementLagDays,
        @NotBlank String currency
) {
    public TermSheet toDomain() {
        HolidayCalendar calendar = (holidays == null || holidays.isEmpty())
                ? HolidayCalendar.weekendsOnly()
                : HolidayCalendar.of(holidays);
        TermSheet.Builder builder = TermSheet.builder()
                .id(id == null || id.isBlank() ? "BOND-API" : id)
                .faceValue(faceValue)
                .couponRate(couponRate)
                .couponFrequency(couponFrequency)
                .issueDate(issueDate)
                .maturityDate(maturityDate)
                .dayCountConvention(dayCountConvention)
                .businessDayConvention(businessDayConvention)
                .holidayCalendar(calendar)
                .endOfMonth(endOfMonth)
                .settlementLagDays(settlementLagDays != null ? settlementLagDays : 2)
                .currency(currency);
        if (firstCouponDate != null) {
            builder.firstCouponDate(firstCouponDate);
        }
        if (redemptionValue != null) {
            builder.redemptionValue(redemptionValue);
        }
        return builder.build();
    }
}
