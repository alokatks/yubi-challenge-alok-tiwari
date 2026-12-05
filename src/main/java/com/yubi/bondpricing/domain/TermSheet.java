package com.yubi.bondpricing.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Currency;
import java.util.Objects;
import java.util.Optional;

/**
 * Immutable, strictly validated bond term sheet.
 * Invalid inputs fail fast with {@link InvalidTermSheetException}; nothing is silently corrected.
 */
public final class TermSheet {

    private static final BigDecimal DEFAULT_PAR = new BigDecimal("100");

    private final String id;
    private final BigDecimal faceValue;
    private final BigDecimal couponRate;
    private final CouponFrequency couponFrequency;
    private final LocalDate issueDate;
    private final LocalDate firstCouponDate;
    private final LocalDate maturityDate;
    private final DayCountType dayCountConvention;
    private final BusinessDayConvention businessDayConvention;
    private final HolidayCalendar holidayCalendar;
    private final boolean endOfMonth;
    private final BigDecimal redemptionValue;
    private final int settlementLagDays;
    private final Currency currency;

    private TermSheet(Builder builder) {
        this.id = requireNonBlank(builder.id, "id");
        this.faceValue = requirePositive(builder.faceValue, "faceValue");
        this.couponRate = requireNonNegative(builder.couponRate, "couponRate");
        this.couponFrequency = requireNonNullField(builder.couponFrequency, "couponFrequency");
        this.issueDate = requireNonNullField(builder.issueDate, "issueDate");
        this.maturityDate = requireNonNullField(builder.maturityDate, "maturityDate");
        this.firstCouponDate = builder.firstCouponDate;
        this.dayCountConvention = requireNonNullField(builder.dayCountConvention, "dayCountConvention");
        this.businessDayConvention = requireNonNullField(builder.businessDayConvention, "businessDayConvention");
        this.holidayCalendar = requireNonNullField(builder.holidayCalendar, "holidayCalendar");
        this.endOfMonth = builder.endOfMonth;
        BigDecimal effectiveRedemption = builder.redemptionValue != null ? builder.redemptionValue : this.faceValue;
        this.redemptionValue = requirePositive(effectiveRedemption, "redemptionValue");
        if (builder.settlementLagDays < 0) {
            throw new InvalidTermSheetException("settlementLagDays must be >= 0, got " + builder.settlementLagDays);
        }
        this.settlementLagDays = builder.settlementLagDays;
        this.currency = requireNonNullField(builder.currency, "currency");

        validateCrossFieldRules();
    }

    private void validateCrossFieldRules() {
        if (!maturityDate.isAfter(issueDate)) {
            throw new InvalidTermSheetException(
                    "maturityDate (" + maturityDate + ") must be strictly after issueDate (" + issueDate + ")");
        }
        if (couponFrequency == CouponFrequency.ZERO) {
            if (couponRate.compareTo(BigDecimal.ZERO) != 0) {
                throw new InvalidTermSheetException(
                        "Zero-coupon bond must have couponRate == 0, got " + couponRate);
            }
            if (firstCouponDate != null) {
                throw new InvalidTermSheetException(
                        "Zero-coupon bond cannot specify firstCouponDate: " + firstCouponDate);
            }
        }
        if (firstCouponDate != null) {
            if (!firstCouponDate.isAfter(issueDate) || firstCouponDate.isAfter(maturityDate)) {
                throw new InvalidTermSheetException(
                        "firstCouponDate (" + firstCouponDate + ") must satisfy issueDate < firstCouponDate <= maturityDate");
            }
        }
    }

    public static Builder builder() {
        return new Builder();
    }

    public String getId() {
        return id;
    }

    public BigDecimal getFaceValue() {
        return faceValue;
    }

    public BigDecimal getCouponRate() {
        return couponRate;
    }

    public CouponFrequency getCouponFrequency() {
        return couponFrequency;
    }

    public LocalDate getIssueDate() {
        return issueDate;
    }

    public Optional<LocalDate> getFirstCouponDate() {
        return Optional.ofNullable(firstCouponDate);
    }

    public LocalDate getMaturityDate() {
        return maturityDate;
    }

    public DayCountType getDayCountConvention() {
        return dayCountConvention;
    }

    public BusinessDayConvention getBusinessDayConvention() {
        return businessDayConvention;
    }

    public HolidayCalendar getHolidayCalendar() {
        return holidayCalendar;
    }

    public boolean isEndOfMonth() {
        return endOfMonth;
    }

    public BigDecimal getRedemptionValue() {
        return redemptionValue;
    }

    public int getSettlementLagDays() {
        return settlementLagDays;
    }

    public Currency getCurrency() {
        return currency;
    }

    public boolean isZeroCoupon() {
        return couponFrequency.isZeroCoupon() || couponRate.compareTo(BigDecimal.ZERO) == 0;
    }

    private static <T> T requireNonNullField(T value, String name) {
        if (value == null) {
            throw new InvalidTermSheetException(name + " must not be null");
        }
        return value;
    }

    private static String requireNonBlank(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new InvalidTermSheetException(name + " must not be blank");
        }
        return value.trim();
    }

    private static BigDecimal requirePositive(BigDecimal value, String name) {
        if (value == null || value.compareTo(BigDecimal.ZERO) <= 0) {
            throw new InvalidTermSheetException(name + " must be > 0, got " + value);
        }
        return value;
    }

    private static BigDecimal requireNonNegative(BigDecimal value, String name) {
        if (value == null || value.compareTo(BigDecimal.ZERO) < 0) {
            throw new InvalidTermSheetException(name + " must be >= 0, got " + value);
        }
        return value;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof TermSheet that)) return false;
        return endOfMonth == that.endOfMonth
                && settlementLagDays == that.settlementLagDays
                && id.equals(that.id)
                && faceValue.compareTo(that.faceValue) == 0
                && couponRate.compareTo(that.couponRate) == 0
                && couponFrequency == that.couponFrequency
                && issueDate.equals(that.issueDate)
                && Objects.equals(firstCouponDate, that.firstCouponDate)
                && maturityDate.equals(that.maturityDate)
                && dayCountConvention == that.dayCountConvention
                && businessDayConvention == that.businessDayConvention
                && holidayCalendar.equals(that.holidayCalendar)
                && redemptionValue.compareTo(that.redemptionValue) == 0
                && currency.equals(that.currency);
    }

    @Override
    public int hashCode() {
        return Objects.hash(
                id,
                faceValue.stripTrailingZeros(),
                couponRate.stripTrailingZeros(),
                couponFrequency,
                issueDate,
                firstCouponDate,
                maturityDate,
                dayCountConvention,
                businessDayConvention,
                holidayCalendar,
                endOfMonth,
                redemptionValue.stripTrailingZeros(),
                settlementLagDays,
                currency);
    }

    public static final class Builder {
        private String id = "BOND-1";
        private BigDecimal faceValue = DEFAULT_PAR;
        private BigDecimal couponRate = BigDecimal.ZERO;
        private CouponFrequency couponFrequency = CouponFrequency.SEMI_ANNUAL;
        private LocalDate issueDate;
        private LocalDate firstCouponDate;
        private LocalDate maturityDate;
        private DayCountType dayCountConvention = DayCountType.ACT_ACT_ICMA;
        private BusinessDayConvention businessDayConvention = BusinessDayConvention.MODIFIED_FOLLOWING;
        private HolidayCalendar holidayCalendar = HolidayCalendar.weekendsOnly();
        private boolean endOfMonth = false;
        private BigDecimal redemptionValue;
        private int settlementLagDays = 2;
        private Currency currency = Currency.getInstance("USD");

        public Builder id(String id) {
            this.id = id;
            return this;
        }

        public Builder faceValue(BigDecimal faceValue) {
            this.faceValue = faceValue;
            return this;
        }

        public Builder faceValue(String faceValue) {
            this.faceValue = parseDecimal(faceValue, "faceValue");
            return this;
        }

        public Builder couponRate(BigDecimal couponRate) {
            this.couponRate = couponRate;
            return this;
        }

        public Builder couponRate(String couponRate) {
            this.couponRate = parseDecimal(couponRate, "couponRate");
            return this;
        }

        public Builder couponFrequency(CouponFrequency couponFrequency) {
            this.couponFrequency = couponFrequency;
            return this;
        }

        public Builder issueDate(LocalDate issueDate) {
            this.issueDate = issueDate;
            return this;
        }

        public Builder firstCouponDate(LocalDate firstCouponDate) {
            this.firstCouponDate = firstCouponDate;
            return this;
        }

        public Builder maturityDate(LocalDate maturityDate) {
            this.maturityDate = maturityDate;
            return this;
        }

        public Builder dayCountConvention(DayCountType dayCountConvention) {
            this.dayCountConvention = dayCountConvention;
            return this;
        }

        public Builder businessDayConvention(BusinessDayConvention businessDayConvention) {
            this.businessDayConvention = businessDayConvention;
            return this;
        }

        public Builder holidayCalendar(HolidayCalendar holidayCalendar) {
            this.holidayCalendar = holidayCalendar;
            return this;
        }

        public Builder endOfMonth(boolean endOfMonth) {
            this.endOfMonth = endOfMonth;
            return this;
        }

        public Builder redemptionValue(BigDecimal redemptionValue) {
            this.redemptionValue = redemptionValue;
            return this;
        }

        public Builder redemptionValue(String redemptionValue) {
            this.redemptionValue = parseDecimal(redemptionValue, "redemptionValue");
            return this;
        }

        public Builder settlementLagDays(int settlementLagDays) {
            this.settlementLagDays = settlementLagDays;
            return this;
        }

        public Builder currency(Currency currency) {
            this.currency = currency;
            return this;
        }

        public Builder currency(String currencyCode) {
            if (currencyCode == null || currencyCode.isBlank()) {
                throw new InvalidTermSheetException("currencyCode must not be blank");
            }
            try {
                this.currency = Currency.getInstance(currencyCode.trim().toUpperCase());
            } catch (IllegalArgumentException ex) {
                throw new InvalidTermSheetException("Unsupported ISO-4217 currency code: " + currencyCode);
            }
            return this;
        }

        public TermSheet build() {
            return new TermSheet(this);
        }

        private static BigDecimal parseDecimal(String raw, String fieldName) {
            if (raw == null || raw.isBlank()) {
                throw new InvalidTermSheetException(fieldName + " must not be blank");
            }
            try {
                return new BigDecimal(raw.trim());
            } catch (NumberFormatException ex) {
                throw new InvalidTermSheetException("Invalid decimal for " + fieldName + ": " + raw);
            }
        }
    }
}
