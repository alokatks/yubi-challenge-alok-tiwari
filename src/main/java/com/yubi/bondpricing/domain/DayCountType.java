package com.yubi.bondpricing.domain;

/**
 * Supported standard bond day-count conventions.
 */
public enum DayCountType {
    THIRTY_360_US("30/360 US"),
    THIRTY_E_360("30E/360"),
    THIRTY_E_360_ISDA("30E/360 ISDA"),
    ACT_360("ACT/360"),
    ACT_365_FIXED("ACT/365 Fixed"),
    ACT_ACT_ISDA("ACT/ACT ISDA"),
    ACT_ACT_ICMA("ACT/ACT ICMA");

    private final String label;

    DayCountType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
