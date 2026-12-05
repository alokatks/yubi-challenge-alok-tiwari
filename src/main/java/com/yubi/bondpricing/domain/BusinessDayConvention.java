package com.yubi.bondpricing.domain;

/**
 * Business-day roll conventions applied when a schedule date falls on a weekend or holiday.
 */
public enum BusinessDayConvention {
    FOLLOWING,
    MODIFIED_FOLLOWING,
    PRECEDING,
    NONE
}
