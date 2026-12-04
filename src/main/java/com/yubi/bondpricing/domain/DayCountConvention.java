package com.yubi.bondpricing.domain;

/**
 * Supported market day-count conventions for accrual and discounting fractions.
 */
public enum DayCountConvention {
    ACT_360,
    ACT_365F,
    THIRTY_360_US,
    THIRTY_E_360,
    ACT_ACT_ISDA,
    ACT_ACT_ICMA
}
