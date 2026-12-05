package com.yubi.bondpricing.domain;

import java.math.BigDecimal;
import java.util.Currency;
import java.util.Objects;

/**
 * Immutable monetary amount paired with an ISO-4217 currency.
 */
public final class Money {

    private final BigDecimal amount;
    private final Currency currency;

    private Money(BigDecimal amount, Currency currency) {
        this.amount = amount;
        this.currency = currency;
    }

    public static Money of(BigDecimal amount, Currency currency) {
        if (amount == null) {
            throw new InvalidTermSheetException("Money amount must not be null");
        }
        if (currency == null) {
            throw new InvalidTermSheetException("Currency must not be null");
        }
        return new Money(amount, currency);
    }

    public static Money of(BigDecimal amount, String currencyCode) {
        if (currencyCode == null || currencyCode.isBlank()) {
            throw new InvalidTermSheetException("Currency code must not be blank");
        }
        try {
            return of(amount, Currency.getInstance(currencyCode.trim().toUpperCase()));
        } catch (IllegalArgumentException ex) {
            throw new InvalidTermSheetException("Unsupported ISO-4217 currency code: " + currencyCode);
        }
    }

    public Money add(Money other) {
        requireSameCurrency(other);
        return new Money(amount.add(other.amount, MathContexts.DECIMAL128), currency);
    }

    public Money subtract(Money other) {
        requireSameCurrency(other);
        return new Money(amount.subtract(other.amount, MathContexts.DECIMAL128), currency);
    }

    public Money multiply(BigDecimal factor) {
        Objects.requireNonNull(factor, "factor must not be null");
        return new Money(amount.multiply(factor, MathContexts.DECIMAL128), currency);
    }

    public Money roundedToCurrencyScale() {
        int scale = Math.max(0, currency.getDefaultFractionDigits());
        return new Money(amount.setScale(scale, MathContexts.ROUNDING_MODE), currency);
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public Currency getCurrency() {
        return currency;
    }

    private void requireSameCurrency(Money other) {
        Objects.requireNonNull(other, "other money must not be null");
        if (!currency.equals(other.currency)) {
            throw new InvalidTermSheetException(
                    "Currency mismatch: " + currency.getCurrencyCode() + " vs " + other.currency.getCurrencyCode());
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Money money)) return false;
        return amount.compareTo(money.amount) == 0 && currency.equals(money.currency);
    }

    @Override
    public int hashCode() {
        return Objects.hash(amount.stripTrailingZeros(), currency);
    }

    @Override
    public String toString() {
        return amount.toPlainString() + " " + currency.getCurrencyCode();
    }
}
