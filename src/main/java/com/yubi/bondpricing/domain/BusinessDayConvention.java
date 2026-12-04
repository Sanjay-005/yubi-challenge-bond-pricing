package com.yubi.bondpricing.domain;

/**
 * Business day adjustment rules applied when scheduled dates fall on weekends or market holidays.
 */
public enum BusinessDayConvention {
    UNADJUSTED,
    FOLLOWING,
    MODIFIED_FOLLOWING,
    PRECEDING,
    MODIFIED_PRECEDING
}
