package com.yubi.bondpricing.domain;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * Immutable bond combining a validated {@link TermSheet} with its deterministic cash-flow schedule.
 */
public final class Bond {

    private final TermSheet termSheet;
    private final List<CashFlow> cashFlows;

    public Bond(TermSheet termSheet, List<CashFlow> cashFlows) {
        this.termSheet = Objects.requireNonNull(termSheet, "termSheet must not be null");
        Objects.requireNonNull(cashFlows, "cashFlows must not be null");
        if (cashFlows.isEmpty()) {
            throw new InvalidTermSheetException("Bond must have at least one cash flow");
        }
        this.cashFlows = List.copyOf(cashFlows);
    }

    public TermSheet getTermSheet() {
        return termSheet;
    }

    public List<CashFlow> getCashFlows() {
        return cashFlows;
    }

    public LocalDate settlementDateFromTradeDate(LocalDate tradeDate) {
        Objects.requireNonNull(tradeDate, "tradeDate must not be null");
        return termSheet.getHolidayCalendar().addBusinessDays(tradeDate, termSheet.getSettlementLagDays());
    }
}
